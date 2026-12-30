using System;
using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Windows;

namespace ICUVideoStreamer.Services
{
    /// <summary>
    /// Ends FFmpeg when WinTAK ends. FFmpeg is a separate program, so on its own it keeps sending
    /// the camera or the screen after WinTAK has gone. Three layers, because WinTAK 5.6 never
    /// raises Application.Exit:
    /// the main window closing (time to finish the recording), the process exiting (.NET allows
    /// about 2 s), and a Windows job object that ends FFmpeg even if WinTAK crashes.
    /// </summary>
    public sealed class HostExit
    {
        private readonly Action<int> _stop; // argument: how long FFmpeg may take, in ms
        private Window _watched;

        /// <summary>WinTAK is closing: start nothing new.</summary>
        public bool IsClosing { get; private set; }

        public HostExit(Action<int> stop)
        {
            _stop = stop;
            AppDomain.CurrentDomain.ProcessExit += (s, e) => Run(1500);
        }

        /// <summary>Call when a stream starts. Earlier, the main window can still be a splash
        /// screen, whose closing doesn't mean that WinTAK ends.</summary>
        public void WatchMainWindow()
        {
            Window main = Application.Current?.MainWindow;
            if (main == null || main == _watched) return;
            if (_watched != null) _watched.Closed -= OnClosed;
            _watched = main;
            _watched.Closed += OnClosed;
        }

        private void OnClosed(object sender, EventArgs e) => Run(3000);

        private void Run(int graceMs)
        {
            IsClosing = true;
            try { _stop(graceMs); }
            catch { /* WinTAK is ending; the job object still ends FFmpeg */ }
        }

        // ── Job object ───────────────────────────────────────────────────────────

        // Never closed on purpose: Windows closes it when WinTAK ends, however it ends, and
        // that is what ends the processes in it.
        private static readonly IntPtr Job = CreateKillOnCloseJob();

        /// <summary>Makes Windows end <paramref name="process"/> together with WinTAK.</summary>
        public static void Tie(Process process)
        {
            try { if (Job != IntPtr.Zero) AssignProcessToJobObject(Job, process.Handle); }
            catch { /* it exited already; there is nothing left to end */ }
        }

        private static IntPtr CreateKillOnCloseJob()
        {
            IntPtr job = CreateJobObject(IntPtr.Zero, null);
            if (job == IntPtr.Zero) return job;
            var info = new ExtendedLimits();
            info.Basic.LimitFlags = 0x2000; // JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE
            SetInformationJobObject(job, 9 /* extended limits */, ref info, Marshal.SizeOf(typeof(ExtendedLimits)));
            return job;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct BasicLimits
        {
            public long PerProcessUserTimeLimit, PerJobUserTimeLimit;
            public uint LimitFlags;
            public UIntPtr MinimumWorkingSetSize, MaximumWorkingSetSize;
            public uint ActiveProcessLimit;
            public UIntPtr Affinity;
            public uint PriorityClass, SchedulingClass;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct ExtendedLimits
        {
            public BasicLimits Basic;
            public ulong ReadOps, WriteOps, OtherOps, ReadBytes, WriteBytes, OtherBytes;
            public UIntPtr ProcessMemoryLimit, JobMemoryLimit, PeakProcessMemoryUsed, PeakJobMemoryUsed;
        }

        [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
        private static extern IntPtr CreateJobObject(IntPtr attributes, string name);

        [DllImport("kernel32.dll", SetLastError = true)]
        private static extern bool SetInformationJobObject(IntPtr job, int infoClass, ref ExtendedLimits info, int length);

        [DllImport("kernel32.dll", SetLastError = true)]
        private static extern bool AssignProcessToJobObject(IntPtr job, IntPtr process);
    }
}
