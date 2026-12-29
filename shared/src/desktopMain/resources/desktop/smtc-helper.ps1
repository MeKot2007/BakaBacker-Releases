# BakaBacker SMTC helper: shows the player in the Windows media controls (SMTC).
# Pure ASCII on purpose: Windows PowerShell 5.1 reads a BOM-less script in the ANSI code page.
#
# Protocol (stdin, one command per line, TAB-separated):
#   meta <TAB> title <TAB> artist <TAB> album <TAB> artUrl <TAB> lengthUs
#   state <TAB> Playing|Paused|Stopped
#   caps <TAB> canPlay <TAB> canPause <TAB> canNext <TAB> canPrev     (1 or 0)
#   position <TAB> positionUs <TAB> lengthUs
#   quit
# Output (stdout): play, pause, stop, next, prev - a system media button was pressed.
$ErrorActionPreference = 'Stop'

$framework = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319'
if (-not (Test-Path (Join-Path $framework 'System.Runtime.WindowsRuntime.dll'))) {
    $framework = Join-Path $env:WINDIR 'Microsoft.NET\Framework\v4.0.30319'
}
$metadata = Join-Path $env:WINDIR 'System32\WinMetadata'
$references = @(
    (Join-Path $framework 'System.Runtime.WindowsRuntime.dll'),
    (Join-Path $metadata 'Windows.Foundation.winmd'),
    (Join-Path $metadata 'Windows.Media.winmd'),
    (Join-Path $metadata 'Windows.Storage.winmd'),
    (Join-Path $metadata 'Windows.Storage.Streams.winmd')
)

$source = @"
using System;
using System.Collections.Concurrent;
using System.Globalization;
using System.Runtime.InteropServices;
using System.Threading;
using Windows.Foundation;
using Windows.Media;
using Windows.Storage.Streams;

namespace BakaBacker
{
    public static class SmtcHelper
    {
        private delegate IntPtr WndProc(IntPtr hWnd, uint msg, IntPtr wParam, IntPtr lParam);

        [StructLayout(LayoutKind.Sequential)]
        private struct POINT { public int X; public int Y; }

        [StructLayout(LayoutKind.Sequential)]
        private struct MSG { public IntPtr Hwnd; public uint Message; public IntPtr WParam; public IntPtr LParam; public uint Time; public POINT Point; }

        [DllImport("user32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
        private static extern IntPtr CreateWindowEx(uint exStyle, string className, string windowName, uint style, int x, int y, int width, int height, IntPtr parent, IntPtr menu, IntPtr instance, IntPtr param);

        [DllImport("user32.dll")]
        private static extern IntPtr DefWindowProc(IntPtr hWnd, uint msg, IntPtr wParam, IntPtr lParam);

        [DllImport("user32.dll", EntryPoint = "SetWindowLongPtrW")]
        private static extern IntPtr SetWindowLongPtr(IntPtr hWnd, int index, IntPtr newLong);

        [DllImport("user32.dll")]
        private static extern bool PostMessage(IntPtr hWnd, uint msg, IntPtr wParam, IntPtr lParam);

        [DllImport("user32.dll")]
        private static extern int GetMessage(out MSG msg, IntPtr hWnd, uint min, uint max);

        [DllImport("user32.dll")]
        private static extern bool TranslateMessage(ref MSG msg);

        [DllImport("user32.dll")]
        private static extern IntPtr DispatchMessage(ref MSG msg);

        private const uint WMApp = 0x8000;
        private const uint WMCommand = WMApp + 1;
        private const uint WMQuit = WMApp + 2;
        private const int GWLP_WNDPROC = -4;
        private const uint WSOverlapped = 0x00000000;

        private static IntPtr window = IntPtr.Zero;
        private static WndProc windowProcedure;
        private static SystemMediaTransportControls controls;
        private static long lengthUs;
        private static readonly BlockingCollection<string> Commands = new BlockingCollection<string>();

        public static int Main()
        {
            // The system media controls need a window of their own; it is never shown.
            window = CreateWindowEx(0, "STATIC", "BakaBacker", WSOverlapped, 0, 0, 0, 0, IntPtr.Zero, IntPtr.Zero, IntPtr.Zero, IntPtr.Zero);
            if (window == IntPtr.Zero)
            {
                Console.Error.WriteLine("no window");
                return 2;
            }
            windowProcedure = WindowProcedure;
            SetWindowLongPtr(window, GWLP_WNDPROC, Marshal.GetFunctionPointerForDelegate(windowProcedure));

            controls = SystemMediaTransportControlsInterop.GetForWindow(window);
            controls.ButtonPressed += new TypedEventHandler<SystemMediaTransportControls, SystemMediaTransportControlsButtonPressedEventArgs>(OnButton);
            controls.DisplayUpdater.Type = MediaPlaybackType.Music;
            controls.PlaybackStatus = MediaPlaybackStatus.Stopped;
            controls.IsEnabled = true;

            Thread reader = new Thread(ReadCommands);
            reader.IsBackground = true;
            reader.Start();

            MSG msg;
            while (GetMessage(out msg, IntPtr.Zero, 0, 0) > 0)
            {
                if (msg.Message == WMQuit) break;
                if (msg.Hwnd == window && msg.Message == WMCommand)
                {
                    string line;
                    while (Commands.TryTake(out line)) Apply(line);
                    continue;
                }
                TranslateMessage(ref msg);
                DispatchMessage(ref msg);
            }
            return 0;
        }

        private static void ReadCommands()
        {
            try
            {
                string line;
                while ((line = Console.In.ReadLine()) != null)
                {
                    if (line == "quit") break;
                    Commands.Add(line);
                    PostMessage(window, WMCommand, IntPtr.Zero, IntPtr.Zero);
                }
            }
            catch (Exception)
            {
            }
            // the application closed the pipe or asked to quit
            PostMessage(window, WMQuit, IntPtr.Zero, IntPtr.Zero);
        }

        private static void Apply(string line)
        {
            try
            {
                string[] parts = line.Split('\t');
                switch (parts[0])
                {
                    case "meta":
                        Meta(parts);
                        break;
                    case "state":
                        controls.PlaybackStatus = Status(parts[1]);
                        break;
                    case "caps":
                        controls.IsPlayEnabled = parts[1] == "1";
                        controls.IsPauseEnabled = parts[2] == "1";
                        controls.IsNextEnabled = parts[3] == "1";
                        controls.IsPreviousEnabled = parts[4] == "1";
                        break;
                    case "position":
                        long position = Parse(parts[1]);
                        lengthUs = parts.Length > 2 ? Parse(parts[2]) : lengthUs;
                        Timeline(position, lengthUs);
                        break;
                }
            }
            catch (Exception error)
            {
                Console.Error.WriteLine(error.Message);
            }
        }

        private static long Parse(string text)
        {
            return long.Parse(text, CultureInfo.InvariantCulture);
        }

        private static void Meta(string[] parts)
        {
            SystemMediaTransportControlsDisplayUpdater updater = controls.DisplayUpdater;
            updater.Type = MediaPlaybackType.Music;
            updater.MusicProperties.Title = Text(parts, 1);
            updater.MusicProperties.Artist = Text(parts, 2);
            updater.MusicProperties.AlbumTitle = Text(parts, 3);
            try
            {
                string art = Text(parts, 4);
                updater.Thumbnail = art.Length > 0 ? RandomAccessStreamReference.CreateFromUri(new Uri(art)) : null;
            }
            catch (Exception)
            {
                updater.Thumbnail = null;
            }
            lengthUs = parts.Length > 5 ? Parse(parts[5]) : lengthUs;
            updater.Update();
        }

        private static string Text(string[] parts, int index)
        {
            return parts.Length > index && parts[index] != "-" ? parts[index] : "";
        }

        private static MediaPlaybackStatus Status(string name)
        {
            switch (name)
            {
                case "Playing": return MediaPlaybackStatus.Playing;
                case "Paused": return MediaPlaybackStatus.Paused;
                default: return MediaPlaybackStatus.Stopped;
            }
        }

        private static void Timeline(long positionUs, long trackLengthUs)
        {
            SystemMediaTransportControlsTimelineProperties timeline = new SystemMediaTransportControlsTimelineProperties();
            TimeSpan end = TimeSpan.FromTicks(trackLengthUs * 10);
            timeline.StartTime = TimeSpan.Zero;
            timeline.MinSeekTime = TimeSpan.Zero;
            timeline.EndTime = end;
            timeline.MaxSeekTime = end;
            timeline.Position = TimeSpan.FromTicks(positionUs * 10);
            controls.UpdateTimelineProperties(timeline);
        }

        private static void OnButton(SystemMediaTransportControls sender, SystemMediaTransportControlsButtonPressedEventArgs args)
        {
            // Arrives on a system thread: only report it to the application.
            switch (args.Button)
            {
                case SystemMediaTransportControlsButton.Play: Console.Out.WriteLine("play"); break;
                case SystemMediaTransportControlsButton.Pause: Console.Out.WriteLine("pause"); break;
                case SystemMediaTransportControlsButton.Stop: Console.Out.WriteLine("stop"); break;
                case SystemMediaTransportControlsButton.Next: Console.Out.WriteLine("next"); break;
                case SystemMediaTransportControlsButton.Previous: Console.Out.WriteLine("prev"); break;
            }
        }

        private static IntPtr WindowProcedure(IntPtr hWnd, uint msg, IntPtr wParam, IntPtr lParam)
        {
            return DefWindowProc(hWnd, msg, wParam, lParam);
        }
    }
}
"@

Add-Type -TypeDefinition $source -ReferencedAssemblies $references
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
[Console]::InputEncoding = [System.Text.Encoding]::UTF8
exit [BakaBacker.SmtcHelper]::Main()
