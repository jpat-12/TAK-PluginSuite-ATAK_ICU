<p align="center">
  <img src="assets/ic_launcher.png" width="120" alt="WinTAK-ICU"/>
</p>

# WinTAK-ICU — WinTAK Plugin

Part of the TAK-PluginSuite-ICU suite. A WinTAK plugin for live video streaming with a camera marker and video link on the map, and GPS-linked position.

> WinTAK is end of life. For new Windows seats, plan on TAKX. This plugin has no TAKX version yet.

## Features

- **FFmpeg-based streaming** — RTMP, RTMPS, RTSP, RTSPS, SRT, UDP
- **Floating status widget** — a persistent plugin-icon HUD (mirrors the ATAK build) that shows a red/green dot and a pulsing **LIVE** label while streaming. Click it to open the pane; drag to relocate (position is remembered). Created at plugin load, so it's visible whether or not the pane is open.
- **Clickable stream URL** — the credential-free stream URL is overlaid on the bottom-left of the preview; click it to copy to the clipboard
- **WinTAK GPS integration** — position updates automatically from WinTAK's location service; no separate GPS setup. A position you type under Manual Location is used instead until you press **Use GPS**
- **Camera marker** — sends one marker with the video link and view cone every 10 s while the pane is loaded, streaming or not, through WinTAK's existing TAK server connection, using your WinTAK callsign and UID
- **Screen share mode** — capture your desktop instead of a camera
- **Optional recording** — save a local copy while streaming
- **TLS** — RTMPS checks the server against a CA certificate you choose. FFmpeg cannot check it over RTSPS

## Requirements

- WinTAK, in the exact version the plugin was built for
- Nothing else. The `.wpk` includes [FFmpeg](https://ffmpeg.org), so it also works on a PC without internet. To use your own `ffmpeg.exe`, set its path in Settings → Stream

## Installation

### Release (.wpk)

From release 3.3.10 on, [Releases](https://github.com/jpat-12/TAK-PluginSuite-ATAK_ICU/releases) has a `.wpk` for WinTAK 5.6, 5.7, 5.8 and 5.9. A `.wpk` only loads in the WinTAK version named in its file name. For WinTAK 5.9, that is `WinTAK-Plugin-ICU-1.0.6-5.9-civ-release.wpk`. Version 1.0.5 was tested in WinTAK 5.6 with a test picture instead of a camera. The builds for 5.7, 5.8 and 5.9 have not been tested inside WinTAK.

Import it in WinTAK's Plugin Manager and restart WinTAK. **WinTAK-ICU** appears in Home → ICU.

### Build it yourself

Visual Studio 2022, WinTAK, and Python 3 on `PATH` (for the `.wpk`).

```
msbuild ICUVideoStreamer.sln -p:Configuration=Release -p:Platform=x64
```

| Property | Default | Use it to |
|---|---|---|
| `WinTakDir` | `C:\Program Files\WinTAK` | say where WinTAK is installed (an environment variable works too) |
| `WinTakSdkVersion` | `5.6.0.151` | build for another WinTAK version, such as `5.9.0.139`. Point `WinTakDir` at that same version |
| `SignThumbprint` | none | sign the DLL with a code-signing certificate from the Windows certificate store |
| `DeployPlugin` | `true` | `false` stops Debug builds from copying the plugin into `<WinTakDir>\Plugins\` |

For the default version, the WinTAK DLLs can also sit in `libs\` (git-ignored; list in `ICUVideoStreamer.csproj`). A Release build also needs FFmpeg for the `.wpk`: run `python get-ffmpeg.py` once. It downloads a fixed version (109 MB), checks its SHA-256 and puts it in `ffmpeg\` (git-ignored).

### Tests

`dotnet test ICUVideoStreamer.Tests` checks the marker CoT, stream URLs and settings on any OS, without WinTAK. [docs/SERVER-TEST.md](docs/SERVER-TEST.md) is the hands-on test with a TAK server.

## Settings

| Tab | What to configure |
|-----|------------------|
| **Stream** | Protocol, URL, stream key, credentials, your own FFmpeg (optional) |
| **Video** | Codec, resolution, frame rate, bitrate, recording |
| **Audio** | Device, codec, bitrate |

Callsign, team, role, and TAK server connection are read directly from WinTAK — no separate configuration needed.

## Architecture

```
VideoStreamModule.cs       MEF entry point — also creates the floating status widget at load
VideoStreamButton.cs       Home ribbon button (ICU group)
VideoStreamDockPane.cs     ViewModel — imports ILocationService + ICotMessageSender
VideoStreamView.xaml       Dock pane UI
StreamStatusWidget.xaml    Floating plugin-icon HUD (owned overlay window); click=open, drag=move
StreamStatusHub.cs         One shared streaming flag the pane writes and the widget reads
SettingsWindow.xaml        settings dialog
Services/
  StreamingService.cs      FFmpeg subprocess management
  FfmpegArguments.cs       Builds the FFmpeg command line
  HostExit.cs              Ends FFmpeg when WinTAK closes or crashes
  VideoSourceSelection.cs  The one place that says what is streamed: a camera or the screen
  KlvService.cs            Camera data (KLV) for SRT and UDP streams
  UrlRedactor.cs           Keeps passwords out of links and logs
Cot/
  CotBuilder.cs            Builds the camera marker CoT
```
