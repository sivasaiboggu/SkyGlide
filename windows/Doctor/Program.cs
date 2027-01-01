using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;
using System.Windows.Automation;
using System.Security.Cryptography;

namespace SkyGlide.Doctor;

// Independent diagnostic. No network, file writes, clipboard, input injection or raw logs.
internal static class Program
{
    private static readonly Stopwatch Clock = Stopwatch.StartNew();
    private static volatile bool stopped;
    private static void Stage(string text) => Console.WriteLine($"{Clock.ElapsedMilliseconds} ms  {text}");
    private static int Fail(string text) { Stage(text); return 1; }

    [MTAThread]
    private static int Main(string[] args)
    {
        Console.CancelKeyPress += (_, e) => { stopped = true; e.Cancel = true; };
        try
        {
            if (args is ["--self-test"]) return SelfTest();
            if (args is ["--mic"]) return Capture(uint.MaxValue);
            if (args is ["--mic", var n] && uint.TryParse(n, out var id) && id < waveInGetNumDevs())
                return Capture(id);
            if (args is ["--notes"]) return WatchNote();
            if (args.Length != 0) return Fail("Unknown option or unavailable input. Run without options to list device numbers.");
            var count = waveInGetNumDevs();
            if (count == 0) return Fail("No recording device. Connect or enable a microphone.");
            Stage($"Detected {count} Windows recording endpoints. Names are local and may identify your hardware.");
            for (uint i = 0; i < count; i++)
                Stage($"--mic {i} · {DeviceName(i)}");
            Stage("Choose --mic [device index] for 3 seconds of signal testing or --notes for a read-only Notepad check. Ctrl+C cancels.");
            return 0;
        }
        catch (Exception e) when (e is ElementNotAvailableException or InvalidOperationException or
            UnauthorizedAccessException or ArgumentException or COMException or System.ComponentModel.Win32Exception)
        {
            return Fail("Target unavailable. Use a regular, non-admin Notepad window and retry.");
        }
    }

    private static string DeviceName(uint index)
    {
        if (waveInGetDevCapsW(index, out var caps, (uint)Marshal.SizeOf<InputCaps>()) != 0)
            return "Name unavailable";
        return new string((caps.Name ?? "").Where(c => !char.IsControl(c)).ToArray()).Trim();
    }

    private static int Signal(ReadOnlySpan<short> pcm)
    {
        if (pcm.IsEmpty) return 0;
        double sum = 0, squares = 0;
        int clipped = 0;
        foreach (var v in pcm)
        {
            sum += v;
            squares += (double)v * v;
            if (Math.Abs((int)v) >= 32760) clipped++;
        }
        if (clipped > pcm.Length / 100) return 2;
        // Remove DC so a stuck endpoint does not count as sound.
        return squares / pcm.Length - Math.Pow(sum / pcm.Length, 2) >= 32 * 32 ? 1 : 0;
    }

    private static int Capture(uint device)
    {
        if (waveInGetNumDevs() == 0) return Fail("No recording device. Connect or enable a microphone.");
        var format = new Format { Tag=1, Channels=1, Rate=16000, Bytes=32000, Align=2, Bits=16 };
        var status = waveInOpen(out var handle, device, ref format, 0, 0, 0);
        if (status != 0) return Fail($"Capture open failed ({status}). Check Windows microphone access for desktop apps, recording format and other apps.");
        Stage($"Opened {(device == uint.MaxValue ? "Windows default" : "device " + device)} · PCM16 mono 16000 Hz. Speak now.");
        // Queue all 250 ms blocks before starting. Read only buffers returned by the driver.
        const int blockBytes = 8000, blocks = 12;
        var data = new byte[blocks * blockBytes];
        var pin = GCHandle.Alloc(data, GCHandleType.Pinned);
        var size = Marshal.SizeOf<Header>();
        var headers = Marshal.AllocHGlobal(size * blocks);
        var prepared = 0;
        try
        {
            for (var i = 0; i < blocks; i++)
            {
                var header = headers + i * size;
                Marshal.StructureToPtr(new Header { Data=pin.AddrOfPinnedObject() + i * blockBytes, Size=blockBytes }, header, false);
                if (waveInPrepareHeader(handle,header,size) != 0) return Fail("Buffer preparation failed. Retry after reconnecting.");
                prepared++;
                if (waveInAddBuffer(handle,header,size) != 0) return Fail("Input queue failed. Reconnect the microphone.");
            }
            if (waveInStart(handle) != 0) return Fail("Input did not start. Close other recording apps.");
            var start = Clock.ElapsedMilliseconds;
            var flags = (int)Marshal.OffsetOf<Header>(nameof(Header.Flags));
            for (var i = 0; i < blocks; i++)
            {
                var header = headers + i * size;
                while ((Marshal.ReadInt32(header, flags) & 1) == 0)
                {
                    if (stopped) return Fail("Cancelled.");
                    if (Clock.ElapsedMilliseconds - start > 5000)
                        return Fail(i == 0 ? "No audio buffers. Check microphone access and device selection."
                            : "Audio stopped mid-test. Reconnect the microphone and retry.");
                    Thread.Sleep(15);
                }
                if (stopped) return Fail("Cancelled.");
                if (Marshal.PtrToStructure<Header>(header).Recorded != blockBytes)
                    return Fail("Short recording. Check the connection.");
                var samples = MemoryMarshal.Cast<byte,short>(data.AsSpan(i * blockBytes, blockBytes));
                int peak = 0;
                foreach (var sample in samples) peak = Math.Max(peak, Math.Abs((int)sample));
                Stage($"Block {i+1}/{blocks} · peak {peak * 100.0 / 32768:F1}% · " +
                    (Signal(samples) switch { 0 => "quiet or constant", 2 => "clipping", _ => "varying signal" }));
            }
            switch (Signal(MemoryMarshal.Cast<byte,short>(data.AsSpan())))
            {
                case 0: return Fail("Near silence. Check mute and the selected device.");
                case 2: return Fail("Clipping. Lower input gain.");
                default: Stage("Signal detected. Check recognition separately in SkyGlide."); return 0;
            }
        }
        finally
        {
            waveInReset(handle);
            // Never release a buffer that a driver still owns. This process exits
            // after a single check even if a disconnected driver fails cleanup.
            var released = true;
            for (var i = 0; i < prepared; i++)
                released &= waveInUnprepareHeader(handle,headers + i * size,size) == 0;
            if (released)
            {
                CryptographicOperations.ZeroMemory(data);
                pin.Free();
                Marshal.FreeHGlobal(headers);
            }
            waveInClose(handle);
        }
    }

    private static bool Match(string value) => value is "hello" or "hello\r" or "hello\r\n";
    private static int WatchNote()
    {
        Stage("Focus a blank Notepad document within 15 seconds. Wait for the armed message before dictating hello.");
        nint target = 0;
        while (!stopped && Clock.ElapsedMilliseconds < 15000)
        {
            var hwnd = GetForegroundWindow();
            if (hwnd != 0)
            {
                GetWindowThreadProcessId(hwnd, out var pid);
                if (pid != 0)
                {
                    using var process = Process.GetProcessById((int)pid);
                    if (process.ProcessName.Equals("notepad", StringComparison.OrdinalIgnoreCase))
                    {
                        var path = process.MainModule?.FileName ?? "";
                        if (path.Equals(Path.Combine(Environment.SystemDirectory,"notepad.exe"),StringComparison.OrdinalIgnoreCase)
                            || path.StartsWith(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),
                                "WindowsApps","Microsoft.WindowsNotepad_"), StringComparison.OrdinalIgnoreCase))
                        { target = hwnd; break; }
                    }
                }
            }
            Thread.Sleep(60);
        }
        if (stopped || target == 0) return Fail("No supported Notepad window. Start a blank document and retry.");
        var root = AutomationElement.FromHandle(target);
        var documents = root.FindAll(TreeScope.Descendants, new OrCondition(
            new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.Document),
            new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.Edit)));
        var fields = documents.Cast<AutomationElement>().Where(x => x.Current.HasKeyboardFocus &&
            !x.Current.IsPassword && !x.Current.IsOffscreen && x.Current.IsEnabled).ToArray();
        if (fields.Length != 1 || !fields[0].TryGetCurrentPattern(TextPattern.Pattern, out var read))
            return Fail("No unique readable editor. Click the document body.");
        var field = fields[0];
        var pattern = (TextPattern)read;
        string Sample()
        {
            if (GetForegroundWindow()!=target || field.Current.IsPassword || !field.Current.HasKeyboardFocus ||
                field.Current.IsOffscreen || !field.Current.IsEnabled) throw new InvalidOperationException();
            return pattern.DocumentRange.GetText(9);
        }
        if (Sample() is not ("" or "\r" or "\r\n")) return Fail("Use a new, empty document.");
        Stage("Armed. Use SkyGlide to type hello into this document.");
        var end = Clock.ElapsedMilliseconds + 30000;
        while (!stopped && Clock.ElapsedMilliseconds < end)
        {
            Thread.Sleep(80);
            if (!Match(Sample())) continue;
            Thread.Sleep(350);
            if (!stopped && Match(Sample())) { Stage("Verified one literal hello. Input source unknown."); return 0; }
        }
        return Fail("No stable exact match. Check dictation and focus.");
    }

    private static int SelfTest()
    {
        if (Marshal.SizeOf<InputCaps>() != 80 || Marshal.SizeOf<Format>() != 18 || Marshal.SizeOf<Header>() != 48 ||
            Signal(new short[100]) != 0 || Signal(new short[]{300,300,300}) != 0 ||
            Signal(new short[]{-800,1000}) != 1 || Signal(new short[]{-32768,32767}) != 2 ||
            !Match("hello\r\n") || Match("hellohello") || Match("hello\nhello")) return 1;
        Stage("PASS x64 audio layout, silence, DC, signal, clipping and literal boundaries. No device opened.");
        return 0;
    }

    [StructLayout(LayoutKind.Sequential, CharSet=CharSet.Unicode)]
    private struct InputCaps
    {
        public ushort Manufacturer, Product;
        public uint Version;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst=32)] public string? Name;
        public uint Formats;
        public ushort Channels, Reserved;
    }
    [DllImport("winmm", ExactSpelling=true)]
    private static extern uint waveInGetDevCapsW(nuint device, out InputCaps caps, uint size);
    [StructLayout(LayoutKind.Sequential,Pack=2)]
    private struct Format { public ushort Tag,Channels; public uint Rate,Bytes; public ushort Align,Bits,Extra; }
    [StructLayout(LayoutKind.Sequential)]
    private struct Header { public nint Data; public uint Size,Recorded; public nuint User; public uint Flags,Loops; public nint Next,Reserved; }
    [DllImport("winmm")] private static extern uint waveInGetNumDevs();
    [DllImport("winmm")] private static extern uint waveInOpen(out nint h,uint id,ref Format f,nint cb,nint instance,uint flags);
    [DllImport("winmm")] private static extern uint waveInPrepareHeader(nint h,nint p,int n);
    [DllImport("winmm")] private static extern uint waveInAddBuffer(nint h,nint p,int n);
    [DllImport("winmm")] private static extern uint waveInStart(nint h);
    [DllImport("winmm")] private static extern uint waveInReset(nint h);
    [DllImport("winmm")] private static extern uint waveInUnprepareHeader(nint h,nint p,int n);
    [DllImport("winmm")] private static extern uint waveInClose(nint h);
    [DllImport("user32")] private static extern nint GetForegroundWindow();
    [DllImport("user32")] private static extern uint GetWindowThreadProcessId(nint hwnd, out uint pid);
}
