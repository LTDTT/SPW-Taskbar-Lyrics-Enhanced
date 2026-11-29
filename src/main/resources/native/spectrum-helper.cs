// SpectrumHelper.cs — 实时音频频谱采集助手（WASAPI 回环）
// 本文件为独立实现（MIT）：从默认输出设备做回环采集，FFT 后输出 4 个频段能量。
// 协议：启动后打印一行 "READY"，随后每约 40ms 打印一行 "l0,l1,l2,l3"（0..1）。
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
        const int BUFFER_MS = 200;   // 回环缓冲
        const int FFT = 256;
        const int HOP = 1024;        // 每 1024 采样出一帧（48kHz ≈ 21ms），输出节流到 ~40ms

        static float[] _window = new float[FFT];
        static float[] _re = new float[FFT];
        static float[] _im = new float[FFT];
        static float[] _ring = new float[HOP * 2];
        static int _ringPos = 0;
        static float[] _bands = new float[4];
        static float[] _peak = new float[4];
        static long _lastPrint;

        static int Main(string[] args)
        {
            try
            {
                if (args.Length > 0)
                {
                    int pid = int.Parse(args[0]);
                    ThreadPool.QueueUserWorkItem(delegate
                    {
                        try
                        {
                            var p = System.Diagnostics.Process.GetProcessById(pid);
                            p.WaitForExit();
                        }
                        catch { }
                        Environment.Exit(0);
                    });
                }
                for (int i = 0; i < FFT; i++) _window[i] = 0.5f - 0.5f * (float)Math.Cos(2 * Math.PI * i / (FFT - 1));

                Guid iidClient = new Guid("1CB9AD4C-DBFA-4C32-B178-C2F568A703B2");
                Guid iidCapture = new Guid("C8ADBD64-E71E-48A0-A4DE-185C395CD317");
                IMMDeviceEnumerator enumerator = (IMMDeviceEnumerator)new DeviceEnumeratorCom();
                IMMDevice device;
                if (enumerator.GetDefaultAudioEndpoint(0, 0, out device) != 0) { Console.WriteLine("no-device"); return 2; }
                object clientObj;
                if (device.Activate(ref iidClient, 23 /*CLSCTX_ALL*/, IntPtr.Zero, out clientObj) != 0) { Console.WriteLine("no-client"); return 3; }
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
                        if (frames > 0 && (flags & 0x2 /*SILENT*/) == 0)
                        {
                            int samples = frames * channels;
                            for (int i = 0; i < frames; i++)
                            {
                                float mono = 0f;
                                for (int c = 0; c < channels; c++)
                                {
                                    float v;
                                    if (tag == 3 /*IEEE_FLOAT*/) v = Marshal.PtrToStructure<float>(data + (i * channels + c) * 4);
                                    else v = Marshal.ReadInt16(data + (i * channels + c) * 2) / 32768f;
                                    mono += v;
                                }
                                _ring[_ringPos % _ring.Length] = mono / channels;
                                _ringPos++;
                                if (_ringPos % HOP == 0) Analyze(rate);
                            }
                        }
                        capture.ReleaseBuffer(frames);
                        capture.GetNextPacketSize(out packet);
                    }
                    Thread.Sleep(8);
                    long now = DateTime.UtcNow.Ticks / TimeSpan.TicksPerMillisecond;
                    if (now - _lastPrint >= 40)
                    {
                        _lastPrint = now;
                        Console.WriteLine(string.Format(CultureInfo.InvariantCulture,
                            "{0:F3},{1:F3},{2:F3},{3:F3}", _bands[0], _bands[1], _bands[2], _bands[3]));
                    }
                }
            }
            catch (Exception e)
            {
                Console.WriteLine("error:" + e.GetType().Name);
                return 1;
            }
        }

        static void Analyze(int rate)
        {
            for (int i = 0; i < FFT; i++)
            {
                _re[i] = _ring[(_ringPos - FFT + i + _ring.Length) % _ring.Length] * _window[i];
                _im[i] = 0f;
            }
            Fft(_re, _im);
            // 4 个对数-ish 频段：低 / 中低 / 中高 / 高
            float[] acc = new float[4];
            int bins = FFT / 2;
            for (int k = 1; k < bins; k++)
            {
                float mag = (float)Math.Sqrt(_re[k] * _re[k] + _im[k] * _im[k]);
                float freq = (float)k * rate / FFT;
                int band = freq < 120 ? 0 : freq < 600 ? 1 : freq < 3000 ? 2 : 3;
                acc[band] += mag;
            }
            // 频段间 3 点模糊：相邻柱子联动，观感更像流体频谱
            float[] blur = new float[4];
            for (int i = 0; i < 4; i++)
            {
                float l = _bands[i > 0 ? i - 1 : 0];
                float r = _bands[i < 3 ? i + 1 : 3];
                blur[i] = (l + 2f * _bands[i] + r) / 4f;
            }
            for (int i = 0; i < 4; i++) _bands[i] = blur[i];
            for (int i = 0; i < 4; i++)
            {
                float v = (float)Math.Pow(acc[i] * 9f, 0.5f);
                if (v > _peak[i]) _peak[i] = v; else _peak[i] *= 0.995f;   // 慢速 AGC
                float norm = _peak[i] < 0.0001f ? 0f : v / (_peak[i] * 1.05f);
                if (norm < _bands[i]) _bands[i] += (norm - _bands[i]) * 0.20f;  // 释放：中间值
                else _bands[i] += (norm - _bands[i]) * 0.62f;                    // 起音：中间值
                if (_bands[i] < 0.02f) _bands[i] = 0.02f;
                if (_bands[i] > 1f) _bands[i] = 1f;
            }
        }

        static void Fft(float[] re, float[] im)
        {
            int n = re.Length;
            for (int i = 1, j = 0; i < n; i++)
            {
                int bit = n >> 1;
                for (; (j & bit) != 0; bit >>= 1) j ^= bit;
                j ^= bit;
                if (i < j) { float t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t; }
            }
            for (int len = 2; len <= n; len <<= 1)
            {
                double ang = -2 * Math.PI / len;
                float wr = (float)Math.Cos(ang), wi = (float)Math.Sin(ang);
                for (int i = 0; i < n; i += len)
                {
                    float cr = 1f, ci = 0f;
                    for (int k = 0; k < len / 2; k++)
                    {
                        float ur = re[i + k], ui = im[i + k];
                        float vr = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci;
                        float vi = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr;
                        re[i + k] = ur + vr; im[i + k] = ui + vi;
                        re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi;
                        float ncr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = ncr;
                    }
                }
            }
        }
    }
}