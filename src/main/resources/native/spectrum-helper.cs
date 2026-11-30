// SpectrumHelper.cs — 实时音频频谱采集助手（WASAPI 回环）
// 本文件为独立实现（MIT）：从默认输出设备做回环采集，2048 点 Hann 窗 FFT，
// 40/250/1k/4k/16k 五个分界点划 4 个真实频段，Parseval 归一化得到每频段 RMS；
// 电平映射采用「不对称 AGC + 软肩压缩」（跟上强音 250ms、跟下弱音 4s，
// level = 1 - exp(-rel^1.2)）——设计思路参考 SPW-island，代码独立实现。
// 协议：启动后打印 "READY"，随后每约 46ms 打印一行 "l0,l1,l2,l3"（0..1）。
// 用法：spectrum-helper.exe [宿主PID]（宿主退出时自动结束）。
using System;
using System.Globalization;
using System.Runtime.InteropServices;
using System.Threading;

namespace SpwTaskbarLyricsEnhanced
{
    [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
    class DeviceEnumeratorCom { }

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
        [PreserveSig] int Initialize(int shareMode, int streamFlags, long bufferDuration, long periodicity, IntPtr format, IntPtr session);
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

    static class Program
    {
        const int AUDCLNT_STREAMFLAGS_LOOPBACK = 0x00020000;
        const int BUFFER_MS = 200;
        const int SIZE = 2048;               // 与设计参考一致的分析帧长（约 46ms @44.1k）
        static double[] _left = new double[SIZE];
        static double[] _right = new double[SIZE];
        static int _used;
        static readonly Levels _levels = new Levels();


        static int Main(string[] args)
        {
            try
            {
                if (args.Length > 0)
                {
                    int pid = int.Parse(args[0]);
                    ThreadPool.QueueUserWorkItem(delegate
                    {
                        try { System.Diagnostics.Process.GetProcessById(pid).WaitForExit(); }
                        catch { }
                        Environment.Exit(0);
                    });
                }
                Guid iidClient = new Guid("1CB9AD4C-DBFA-4C32-B178-C2F568A703B2");
                Guid iidCapture = new Guid("C8ADBD64-E71E-48A0-A4DE-185C395CD317");
                IMMDeviceEnumerator enumerator = (IMMDeviceEnumerator)new DeviceEnumeratorCom();
                IMMDevice device;
                if (enumerator.GetDefaultAudioEndpoint(0, 0, out device) != 0) { Console.WriteLine("no-device"); return 2; }
                object clientObj;
                if (device.Activate(ref iidClient, 23, IntPtr.Zero, out clientObj) != 0) { Console.WriteLine("no-client"); return 3; }
                IAudioClient client = (IAudioClient)clientObj;
                IntPtr fmtPtr;
                if (client.GetMixFormat(out fmtPtr) != 0) { Console.WriteLine("no-format"); return 4; }
                int channels = Marshal.ReadInt16(fmtPtr, 2);
                int rate = Marshal.ReadInt32(fmtPtr, 4);
                int tag = Marshal.ReadInt16(fmtPtr, 0);
                long buffer = (long)rate * BUFFER_MS / 1000 * 10000L;
                if (client.Initialize(0, AUDCLNT_STREAMFLAGS_LOOPBACK, buffer, 0, fmtPtr, IntPtr.Zero) != 0) { Console.WriteLine("init-failed"); return 5; }
                object capObj;
                if (client.GetService(ref iidCapture, out capObj) != 0) { Console.WriteLine("no-capture"); return 6; }
                IAudioCaptureClient capture = (IAudioCaptureClient)capObj;
                client.Start();
                Console.WriteLine("READY");
                Console.Out.Flush();

                while (true)
                {
                    int packet;
                    capture.GetNextPacketSize(out packet);
                    while (packet > 0)
                    {
                        IntPtr data; int frames; int flags; long a, b;
                        capture.GetBuffer(out data, out frames, out flags, out a, out b);
                        if (frames > 0)
                        {
                            bool silent = (flags & 0x2) != 0;
                            for (int i = 0; i < frames; i++)
                            {
                                // SILENT 包推 0：静音期也维持 46ms 的输出节奏，
                                // 电平映射的「静音 0.5s 复位参考」才有机会跑
                                float l = 0f, r = 0f;
                                if (!silent)
                                {
                                    l = Sample(data, i * channels, tag);
                                    r = channels >= 2 ? Sample(data, i * channels + 1, tag) : l;
                                }
                                _left[_used] = l;
                                _right[_used] = r;
                                if (++_used == SIZE)
                                {
                                    _used = 0;
                                    Emit(Analyze(rate));
                                }
                            }
                        }
                        capture.ReleaseBuffer(frames);
                        capture.GetNextPacketSize(out packet);
                    }
                    Thread.Sleep(5);
                }
            }
            catch (Exception e)
            {
                Console.WriteLine("error:" + e.GetType().Name);
                return 1;
            }
        }

        static float Sample(IntPtr data, int index, int tag)
        {
            if (tag == 3) return Marshal.PtrToStructure<float>(data + index * 4);
            return Marshal.ReadInt16(data + index * 2) / 32768f;
        }

        static double[] Analyze(int rate)
        {
            double[] pa = Power(_left);
            double[] pb = Power(_right);
            int[] edges = { 40, 250, 1000, 4000, 16000 };
            double[] rms = new double[4];
            for (int band = 0; band < 4; band++)
            {
                double power = 0;
                int start = Math.Max(1, (int)Math.Ceiling(edges[band] * (double)SIZE / rate));
                int end = Math.Min(SIZE / 2, (int)Math.Ceiling(edges[band + 1] * (double)SIZE / rate));
                for (int i = start; i < end; i++) power += (pa[i] + pb[i]) * 0.5;
                // Parseval：计入负频半轴与 Hann 窗平方增益，得到真实 RMS
                double windowPower = 3.0 * (SIZE - 1) / 8;
                rms[band] = Math.Sqrt(2 * power / (SIZE * windowPower));
            }
            return _levels.Map(rms, (double)SIZE / rate);
        }

        static void Emit(double[] levels)
        {
            Console.WriteLine(string.Format(CultureInfo.InvariantCulture,
                "{0:F4},{1:F4},{2:F4},{3:F4}", levels[0], levels[1], levels[2], levels[3]));
        }

        static double[] Power(double[] samples)
        {
            double[] re = new double[SIZE], im = new double[SIZE];
            for (int i = 0; i < SIZE; i++)
                re[i] = samples[i] * (0.5 - 0.5 * Math.Cos(2 * Math.PI * i / (SIZE - 1)));
            for (int i = 1, j = 0; i < SIZE; i++)
            {
                int bit = SIZE >> 1;
                for (; (j & bit) != 0; bit >>= 1) j ^= bit;
                j ^= bit;
                if (i < j) { double t = re[i]; re[i] = re[j]; re[j] = t; }
            }
            for (int len = 2; len <= SIZE; len <<= 1)
            {
                double ang = -2 * Math.PI / len;
                double c = Math.Cos(ang), s2 = Math.Sin(ang);
                for (int start = 0; start < SIZE; start += len)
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
            for (int i = 0; i < SIZE; i++) re[i] = re[i] * re[i] + im[i] * im[i];
            return re;
        }
    }

    // 电平映射：不对称 AGC（快跟上/慢跟下）+ 软肩压缩。设计思路参考 SPW-island，独立实现。
    sealed class Levels
    {
        const double NoiseFloor = 0.0003;
        double _reference;
        double _silent;

        internal double[] Map(double[] rms, double frameSeconds)
        {
            double peak = 0;
            foreach (double v in rms) if (v > peak) peak = v;
            if (peak < NoiseFloor)
            {
                _silent += frameSeconds;
                if (_silent >= 0.5) _reference = 0;
                return new double[4];
            }
            _silent = 0;
            double target = Math.Max(0.004, peak);
            if (_reference == 0) _reference = target;
            else
            {
                // 跟上强音 250ms、跟下弱音 4s：瞬态保留冲劲，稳态不顶满
                double tau = target > _reference ? 0.25 : 4.0;
                _reference += (target - _reference) * (1 - Math.Exp(-frameSeconds / tau));
            }
            double[] levels = new double[4];
            for (int i = 0; i < 4; i++)
            {
                if (rms[i] < NoiseFloor) continue;
                double rel = rms[i] / (_reference * 1.25);
                // 软肩：稳态约 53%，瞬态更高，顶部渐近不削波
                levels[i] = 1 - Math.Exp(-Math.Pow(rel, 1.2));
            }
            return levels;
        }
    }
}