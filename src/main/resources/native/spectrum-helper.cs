// SpectrumHelper.cs — 实时音频频谱采集助手（本项目自研，MIT）
//
// 架构参考 SPW-island 的实现思路（按进程回环 / 事件驱动 / 静音复位），
// 代码独立实现；Windows 平台接口声明来自 SDK 的公开 ABI。
//
// 采集策略：
//   1. 优先「按进程回环」（Windows 11 / Server 20348+）：只抓目标进程
//      自己发出的声音，通知音/系统提示不会污染频谱；
//   2. 失败回落「全局回环」（任何 Windows）；
//   3. 输出统一 44.1kHz/16bit/立体声（AUTOCONVERTPCM 自动换算）。
//
// 协议：启动后打印 "READY"，每 2048 采样打印一行 "l0,l1,l2,l3"（0..1）；
//      静音超过 150ms 打印 "0,0,0,0" 并复位 AGC。
// 用法：spectrum-helper.exe [目标PID]；宿主退出或 stdin 关闭时自动结束。
using System;
using System.Globalization;
using System.Runtime.InteropServices;
using System.Threading;

namespace SpwTaskbarLyricsEnhanced
{
    // ─────────────────────────── 平台接口声明（SDK ABI） ───────────────────────────

    [StructLayout(LayoutKind.Explicit, Size = 24)]
    struct ActivationVariant
    {
        [FieldOffset(0)] public ushort Type;
        [FieldOffset(8)] public uint Size;
        [FieldOffset(16)] public IntPtr Data;
    }

    [StructLayout(LayoutKind.Sequential, Pack = 2)]
    struct WaveFormat
    {
        public ushort Tag, Channels;
        public uint SampleRate, BytesPerSecond;
        public ushort BlockAlign, BitsPerSample, ExtraSize;
    }

    [ComImport, Guid("72A22D78-CDE4-431D-B8CC-843A71199B6D"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IActivationOperation
    {
        void GetActivateResult(out int result, [MarshalAs(UnmanagedType.IUnknown)] out object instance);
    }

    [ComImport, Guid("41D949AB-9862-444A-80F6-C261334DA5EB"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface ICompletionHandler
    {
        void ActivateCompleted(IActivationOperation operation);
    }

    [ComImport, Guid("94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IAgileObject { }

    [ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IMMDeviceEnumerator
    {
        [PreserveSig] int EnumAudioEndpoints(int flow, int stateMask, out IntPtr devices);
        [PreserveSig] int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice device);
        [PreserveSig] int GetDevice([MarshalAs(UnmanagedType.LPWStr)] string id, out IMMDevice device);
        [PreserveSig] int RegisterEndpointNotificationCallback(IntPtr client);
        [PreserveSig] int UnregisterEndpointNotificationCallback(IntPtr client);
    }

    [ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IMMDevice
    {
        [PreserveSig] int Activate([In] ref Guid iid, int clsCtx, IntPtr activationParams, [MarshalAs(UnmanagedType.IUnknown)] out object iface);
        [PreserveSig] int OpenPropertyStore(int access, out IntPtr store);
        [PreserveSig] int GetId([MarshalAs(UnmanagedType.LPWStr)] out string id);
        [PreserveSig] int GetState(out int state);
    }

    [ComImport, Guid("1CB9AD4C-DBFA-4C32-B178-C2F568A703B2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IAudioClient
    {
        [PreserveSig] int Initialize(int shareMode, uint streamFlags, long bufferDuration, long periodicity, IntPtr format, IntPtr session);
        [PreserveSig] int GetBufferSize(out int frames);
        [PreserveSig] int GetStreamLatency(out long latency);
        [PreserveSig] int GetCurrentPadding(out int padding);
        [PreserveSig] int IsFormatSupported(int shareMode, IntPtr format, out IntPtr closest);
        [PreserveSig] int GetMixFormat(out IntPtr format);
        [PreserveSig] int GetDevicePeriod(out long defaultPeriod, out long minimumPeriod);
        [PreserveSig] int Start();
        [PreserveSig] int Stop();
        [PreserveSig] int Reset();
        [PreserveSig] int SetEventHandle(IntPtr handle);
        [PreserveSig] int GetService([In] ref Guid iid, [MarshalAs(UnmanagedType.IUnknown)] out object service);
    }

    [ComImport, Guid("C8ADBD64-E71E-48A0-A4DE-185C395CD317"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IAudioCaptureClient
    {
        [PreserveSig] int GetBuffer(out IntPtr data, out int frames, out int flags, out long devPos, out long qpcPos);
        [PreserveSig] int ReleaseBuffer(int frames);
        [PreserveSig] int GetNextPacketSize(out int frames);
    }

    static class Native
    {
        [DllImport("Mmdevapi.dll", CharSet = CharSet.Unicode, ExactSpelling = true)]
        internal static extern int ActivateAudioInterfaceAsync(
            string path, ref Guid iid, ref ActivationVariant parameters,
            ICompletionHandler handler, out IActivationOperation operation);
    }

    [ComVisible(true), ClassInterface(ClassInterfaceType.None)]
    sealed class Activation : ICompletionHandler, IAgileObject
    {
        internal readonly ManualResetEvent Done = new ManualResetEvent(false);
        internal object Client;
        internal int Hr = -1;
        public void ActivateCompleted(IActivationOperation operation)
        {
            try { int hr; operation.GetActivateResult(out hr, out Client); Hr = hr; }
            catch { Hr = -1; }
            finally { Done.Set(); }
        }
    }

    // ─────────────────────────── 采集主流程（本项目代码） ───────────────────────────

    static class Program
    {
        const uint AUDCLNT_STREAMFLAGS_LOOPBACK = 0x00020000;
        const uint AUDCLNT_STREAMFLAGS_EVENTCALLBACK = 0x00040000;
        const uint AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM = 0x80000000;
        const int BUFFER_MS = 200;
        const int TARGET_RATE = 44100;

        static volatile bool stopping;

        [MTAThread]
        static int Main(string[] args)
        {
            // stdin 看门狗：宿主关闭管道（或发任意行）即优雅退出
            new Thread(() => { try { Console.In.ReadLine(); } catch { } stopping = true; })
            { IsBackground = true }.Start();
            if (args.Length > 0)
            {
                int pid = int.Parse(args[0]);
                ThreadPool.QueueUserWorkItem(delegate
                {
                    try { System.Diagnostics.Process.GetProcessById(pid).WaitForExit(); }
                    catch { }
                    stopping = true;
                });
            }
            try
            {
                IAudioClient client = OpenPerProcessLoopback(args.Length > 0 ? int.Parse(args[0]) : 0);
                string mode = "process";
                if (client == null) { client = OpenGlobalLoopback(); mode = "global"; }
                if (client == null) { Console.WriteLine("no-device"); return 2; }
                Run(client);
                return 0;
            }
            catch (Exception e)
            {
                Console.WriteLine("error:" + e.GetType().Name);
                return 1;
            }
        }

        // 按进程回环：只抓目标进程的声音（Win11 / Server 20348+）。
        // 不可用时返回 null，由调用方回落全局回环。
        static IAudioClient OpenPerProcessLoopback(int pid)
        {
            if (pid <= 0) return null;
            try
            {
                IntPtr blob = Marshal.AllocHGlobal(12);
                try
                {
                    Marshal.WriteInt32(blob, 0, 1);  // AUDIOCLIENT_ACTIVATION_TYPE_PROCESS_LOOPBACK
                    Marshal.WriteInt32(blob, 4, pid);
                    Marshal.WriteInt32(blob, 8, 0);  // INCLUDE_TARGET_PROCESS_TREE
                    var parameters = new ActivationVariant { Type = 65, Size = 12, Data = blob };
                    Guid iid = typeof(IAudioClient).GUID;
                    var activation = new Activation();
                    IActivationOperation operation;
                    int hr = Native.ActivateAudioInterfaceAsync(
                        "VAD\\Process_Loopback", ref iid, ref parameters, activation, out operation);
                    if (hr < 0) return null;
                    if (!activation.Done.WaitOne(10000)) return null;
                    if (activation.Hr < 0 || activation.Client == null) return null;
                    return (IAudioClient)activation.Client;
                }
                finally { Marshal.FreeHGlobal(blob); }
            }
            catch { return null; }
        }

        // 全局回环：任何 Windows 都可用（抓系统混音，含通知音）。
        static IAudioClient OpenGlobalLoopback()
        {
            Guid iid = typeof(IAudioClient).GUID;
            IMMDeviceEnumerator enumerator = (IMMDeviceEnumerator)new DeviceEnumeratorCom();
            IMMDevice device;
            if (enumerator.GetDefaultAudioEndpoint(0, 0, out device) != 0) return null;
            object client;
            if (device.Activate(ref iid, 23, IntPtr.Zero, out client) != 0) return null;
            return (IAudioClient)client;
        }

        [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
        class DeviceEnumeratorCom { }

        static void Run(IAudioClient client)
        {
            // 统一输出 44.1k/16bit/立体声（AUTOCONVERTPCM 自动换算）；
            // 初始化失败再退回混音格式（分析端按实际采样率算频段）。
            int rate = TARGET_RATE;
            int tag = 1;
            WaveFormat format = new WaveFormat
            {
                Tag = 1, Channels = 2, SampleRate = TARGET_RATE,
                BytesPerSecond = TARGET_RATE * 4, BlockAlign = 4, BitsPerSample = 16
            };
            IntPtr fmtPtr = Marshal.AllocHGlobal(Marshal.SizeOf(typeof(WaveFormat)));
            Marshal.StructureToPtr(format, fmtPtr, false);
            uint flags = AUDCLNT_STREAMFLAGS_LOOPBACK | AUDCLNT_STREAMFLAGS_EVENTCALLBACK | AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM;
            int hr = client.Initialize(0, flags, BUFFER_MS * 10000L, 0, fmtPtr, IntPtr.Zero);
            if (hr < 0)
            {
                // 回退：混音格式
                client.GetMixFormat(out fmtPtr);
                rate = Marshal.ReadInt32(fmtPtr, 4);
                tag = Marshal.ReadInt16(fmtPtr, 0);
                hr = client.Initialize(0, AUDCLNT_STREAMFLAGS_LOOPBACK | AUDCLNT_STREAMFLAGS_EVENTCALLBACK,
                    BUFFER_MS * 10000L, 0, fmtPtr, IntPtr.Zero);
                if (hr < 0) throw new COMException("Initialize failed", hr);
            }
            else
            {
                Marshal.FreeHGlobal(fmtPtr);   // 用完即放
            }

            Guid iidCapture = typeof(IAudioCaptureClient).GUID;
            object service;
            client.GetService(ref iidCapture, out service);
            IAudioCaptureClient capture = (IAudioCaptureClient)service;

            var ready = new AutoResetEvent(false);
            client.SetEventHandle(ready.SafeWaitHandle.DangerousGetHandle());
            client.Start();
            Console.WriteLine("READY");
            Console.Out.Flush();

            Spectrum spectrum = new Spectrum(rate);
            DateTime lastSound = DateTime.UtcNow;
            try
            {
                while (!stopping)
                {
                    ready.WaitOne(100);
                    int packet;
                    capture.GetNextPacketSize(out packet);
                    while (packet > 0)
                    {
                        IntPtr data; int frames; int flags2; long a, b;
                        capture.GetBuffer(out data, out frames, out flags2, out a, out b);
                        try
                        {
                            if (frames > 0)
                            {
                                bool silent = (flags2 & 0x2) != 0;
                                for (int i = 0; i < frames; i++)
                                {
                                    float l = 0f, r = 0f;
                                    if (!silent)
                                    {
                                        l = Sample(data, i * 2, tag);
                                        r = Sample(data, i * 2 + 1, tag);
                                    }
                                    string line = spectrum.Push(ToShort(l), ToShort(r));
                                    if (line != null)
                                    {
                                        Console.WriteLine(line);
                                        lastSound = DateTime.UtcNow;
                                    }
                                }
                            }
                        }
                        finally { capture.ReleaseBuffer(frames); }
                        capture.GetNextPacketSize(out packet);
                    }
                    // 静音 150ms：复位 AGC 并输出全零（柱子干净归零，不留滞影）
                    if ((DateTime.UtcNow - lastSound).TotalMilliseconds >= 150)
                    {
                        spectrum.Reset();
                        Console.WriteLine("0,0,0,0");
                        lastSound = DateTime.UtcNow;
                    }
                }
            }
            finally
            {
                client.Stop();
                Marshal.ReleaseComObject(service);
            }
        }

        static float Sample(IntPtr data, int index, int tag)
        {
            if (tag == 3) return Marshal.PtrToStructure<float>(data + index * 4);
            return Marshal.ReadInt16(data + index * 2) / 32768f;
        }

        static short ToShort(float v)
        {
            int s = (int)(v * 32767f);
            if (s > short.MaxValue) s = short.MaxValue;
            if (s < short.MinValue) s = short.MinValue;
            return (short)s;
        }
    }

    // ─────────────── 分析：2048 点 Hann FFT + 电平映射（本项目代码） ───────────────

    internal sealed class Spectrum
    {
        private const int Size = 2048;
        private readonly double[] left = new double[Size], right = new double[Size];
        private readonly SpectrumLevels levels;
        private readonly double rate;
        private int used;

        internal Spectrum(double sampleRate)
        {
            rate = sampleRate;
            levels = new SpectrumLevels(Size / sampleRate);
        }

        internal string Push(short l, short r)
        {
            left[used] = l / 32768.0; right[used++] = r / 32768.0;
            if (used != Size) return null;
            used = 0;
            double[] a = Power(left), b = Power(right);
            // 9 个对数频段（40Hz..16kHz 等比划分）：任意柱数都有真实数据
            const int bands = 9;
            double[] rms = new double[bands];
            for (int band = 0; band < bands; band++)
            {
                double f0 = 40.0 * Math.Pow(400.0, band / (double)bands);
                double f1 = 40.0 * Math.Pow(400.0, (band + 1) / (double)bands);
                double power = 0;
                int start = Math.Max(1, (int)Math.Ceiling(f0 * Size / rate));
                int end = Math.Min(Size / 2, (int)Math.Ceiling(f1 * Size / rate));
                for (int i = start; i < end; i++) power += (a[i] + b[i]) * .5;
                double windowPower = 3.0 * (Size - 1) / 8;
                rms[band] = Math.Sqrt(2 * power / (Size * windowPower));
            }
            double[] mapped = levels.Map(rms);
            return String.Join(",", Array.ConvertAll(mapped,
                v => v.ToString("F4", CultureInfo.InvariantCulture)));
        }

        internal void Reset() { used = 0; levels.Reset(); }

        private static double[] Power(double[] samples)
        {
            double[] re = new double[Size], im = new double[Size];
            for (int i = 0; i < Size; i++)
                re[i] = samples[i] * (0.5 - 0.5 * Math.Cos(2 * Math.PI * i / (Size - 1)));
            for (int i = 1, j = 0; i < Size; i++)
            {
                int bit = Size >> 1;
                for (; (j & bit) != 0; bit >>= 1) j ^= bit;
                j ^= bit;
                if (i < j) { double t = re[i]; re[i] = re[j]; re[j] = t; }
            }
            for (int len = 2; len <= Size; len <<= 1)
            {
                double ang = -2 * Math.PI / len;
                double c = Math.Cos(ang), s2 = Math.Sin(ang);
                for (int start = 0; start < Size; start += len)
                {
                    double wr = 1, wi = 0;
                    for (int k = 0; k < len / 2; k++)
                    {
                        int even = start + k, odd = even + len / 2;
                        double tr = re[odd] * wr - im[odd] * wi;
                        double ti = re[odd] * wi + im[odd] * wr;
                        re[odd] = re[even] - tr; im[odd] = im[even] - ti;
                        re[even] += tr; im[even] += ti;
                        double nr = wr * c - wi * s2;
                        wi = wr * s2 + wi * c; wr = nr;
                    }
                }
            }
            for (int i = 0; i < Size; i++) re[i] = re[i] * re[i] + im[i] * im[i];
            return re;
        }
    }

    internal sealed class SpectrumLevels
    {
        private const double NoiseFloor = 0.0003;
        private readonly double _frameSeconds;
        private double _reference;
        private double _silent;

        internal SpectrumLevels(double frameSeconds) { _frameSeconds = frameSeconds; }

        internal double[] Map(double[] rms)
        {
            double peak = 0;
            foreach (double v in rms) if (v > peak) peak = v;
            if (peak < NoiseFloor)
            {
                _silent += _frameSeconds;
                if (_silent >= 0.5) _reference = 0;
                return new double[rms.Length];
            }
            _silent = 0;
            double target = Math.Max(0.004, peak);
            if (_reference == 0) _reference = target;
            else
            {
                double tau = target > _reference ? 0.25 : 4.0;
                _reference += (target - _reference) * (1 - Math.Exp(-_frameSeconds / tau));
            }
            double[] levels = new double[rms.Length];
            for (int i = 0; i < rms.Length; i++)
            {
                if (rms[i] < NoiseFloor) continue;
                double rel = rms[i] / (_reference * 1.25);
                levels[i] = 1 - Math.Exp(-Math.Pow(rel, 1.2));
            }
            return levels;
        }

        internal void Reset() { _reference = 0; _silent = 0; }
    }
}