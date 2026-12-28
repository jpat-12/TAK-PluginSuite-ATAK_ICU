# ATAK-ICU: live video from your phone, on the TAK map

Turn a phone's own camera into a live video feed that your team can open from the map. It works like
drone video in ATAK, without the drone.

There are two separate plugins here:

| Plugin | Runs on | Ready to install? |
|---|---|---|
| **ATAK-ICU** | Android, with ATAK 5.6, 5.7, 5.8 or 5.9 | Yes, from [Releases](https://github.com/jpat-12/TAK-PluginSuite-ATAK_ICU/releases). ATAK 5.9 needs release 3.3.10 or later |
| **WinTAK-ICU** | Windows, with WinTAK 5.6, 5.7, 5.8 or 5.9 | From release 3.3.10 on, as a `.wpk` file in [Releases](https://github.com/jpat-12/TAK-PluginSuite-ATAK_ICU/releases). It hasn't been run inside WinTAK yet. [How to install or build it](WinTAK/README.md) |

![How video gets from the camera to other people's maps](docs/flow-tak-pluginsuite-icu.png)

## What it looks like

![A map with ALPHA 1's marker and a blue wedge showing where the camera points, next to the ATAK-ICU panel, which says LIVE, 720p, 2 viewers, and shows the camera picture and the Stop, Record, LAN and Blackout buttons](docs/images/live-broadcast.png)

*Simulated: ATAK-ICU while it is live, with a made-up map and camera picture. The blue wedge shows which way the phone's camera points.*

<img src="docs/images/broadcast-settings.png" width="420" alt="The Settings page with Scan QR to Fill In Stream URL, Broadcast Alias, Destination Type, Push Protocol, Server Address, Port and Stream Path">

*Simulated: the settings for sending to a media server. The server and names are made up.*

**New to TAK?** TAK (Team Awareness Kit) is a family of map apps that show a team where everyone is. **ATAK** is
the Android app and **WinTAK** the Windows one. A **plugin** is an add-on you install next to the app.

## What you need (Android)

- A phone or tablet with **ATAK-CIV 5.6, 5.7, 5.8 or 5.9**. The version is shown on ATAK's start-up screen.
- One way for viewers to reach the video:
  - **Same network:** everyone is on the same Wi-Fi, VPN or mesh as your phone. No server needed.
  - **Media server:** a server such as [MediaMTX](https://github.com/bluenviron/mediamtx) or a TAK Restreamer.
    Use this when viewers are elsewhere, or when many people watch.

## Install on Android

1. On the device, open the [latest release](https://github.com/jpat-12/TAK-PluginSuite-ATAK_ICU/releases/latest) and
   download the APK with **your ATAK version** in its name, for example `…-ATAK-5.8-civ-release.apk` for ATAK 5.8.
   A plugin built for one version won't load in another.
2. Open the file and tap **Install**. If Android asks, allow your browser or file manager to install apps.
3. Open ATAK. If it asks whether to load the new plugin, accept. If it doesn't ask, open ATAK's menu (☰), choose
   **Plugins** and turn on **ATAK-ICU**.

**Upgrading from a 2.x version?** Uninstall the old plugin first. Android refuses 3.x over 2.x.

## Your first broadcast

1. Tap the ATAK-ICU icon in ATAK's toolbar or menu.
2. Tap **Settings** and choose a **Destination Type**:
   - **Local Area Network (this device)**: nothing else to fill in.
   - **Media Server, MediaMTX, TAK Restreamer**: enter the server address, port and stream path you were given,
     and a user name and password if it has them. **Scan QR to Fill In Stream URL** can do this for you.
3. Tap **Save**.
4. Tap **Start preview** to check the picture. Nothing leaves the phone yet.
5. Tap **Broadcast** and confirm. The status changes to **LIVE**.
6. Teammates tap your marker on their map and open its video.
7. Tap **Stop** when you're done.

Broadcasting shows your camera to everyone who can reach the feed, so check what is in view first.

## If something goes wrong

| Problem | What to check |
|---|---|
| ATAK won't load the plugin | The version in the APK's file name must match your ATAK |
| Teammates see your marker but no video | On **Local Area Network**, their device must be able to reach your phone on port `8554`. Guest Wi-Fi and mobile networks often block this. Use a media server instead |
| The media server never shows the stream | Check the address, port, path and login. The usual ports are RTMP `1935` and RTSP `8554` |
| SRT does nothing | SRT isn't supported on Android yet. Choose RTSP or RTMP |
| The video stutters | Lower **Resolution**, **Frame Rate** or **Bitrate** in Settings |

To remove the plugin, uninstall **ATAK-ICU** in Android's **Settings → Apps**.

## Setting up many devices

Every setting can be sent to devices in an ATAK preference file, by data package or by device management. See
[`ATAK5.8/docs/PREF_FILE.md`](ATAK5.8/docs/PREF_FILE.md) and the
[template](ATAK5.8/docs/icu-settings-template.pref).

## What works

| | Video source | Sending | On the map |
|---|---|---|---|
| **ATAK-ICU** | Phone camera or USB webcam | From the phone itself (RTSP), or to a server (RTSP, RTMP). SRT is planned | Your own marker carries the video and its viewing direction |
| **WinTAK-ICU** | Webcam or screen share, through [FFmpeg](https://ffmpeg.org) | RTMP, RTMPS, RTSP, RTSPS, SRT, UDP | A video marker, resent every 10 seconds |

[CHANGELOG.md](CHANGELOG.md) lists what is new in each version and what hadn't been tested on a phone when it was
written. The release notes say which ATAK versions and stream types have been tried.

## For developers

The two plugins share no code. Each uses what its platform offers for video. The ATAK plugin has one folder per
ATAK version, because each builds against its own SDK.

| Folder | Builds for |
|---|---|
| [`ATAK5.9/`](ATAK5.9/README.md) | ATAK-CIV 5.9.0.4 |
| [`ATAK5.8/`](ATAK5.8/README.md) | ATAK-CIV 5.8.0.4 |
| [`ATAK5.7/`](ATAK5.7/README.md) | ATAK-CIV 5.7.0.7 |
| [`ATAK5.6/`](ATAK5.6/README.md) | ATAK-CIV 5.6.0 |
| [`WinTAK/`](WinTAK/README.md) | WinTAK 5.6, 5.7, 5.8 and 5.9, one build for each (C#, Visual Studio 2022) |

To build for Android you need JDK 17, the Android SDK, and the matching ATAK-CIV SDK from
[tak.gov](https://tak.gov) (free account).

```bash
cd ATAK5.8                                   # or 5.6, 5.7, 5.9
cp local.properties.example local.properties # then set the paths inside
./gradlew :app:assembleCivDebug
```

An APK you build is signed with a developer key, so it loads in the developer ATAK that comes with the SDK, not in
ATAK from Google Play. For Windows, open `WinTAK/ICUVideoStreamer.sln` and follow
[WinTAK/README.md](WinTAK/README.md). The design is explained in
[ATAK5.6/docs/ARCHITECTURE.md](ATAK5.6/docs/ARCHITECTURE.md).

## Support

Found a problem? [Open an issue](https://github.com/jpat-12/TAK-PluginSuite-ATAK_ICU/issues) with your ATAK version,
device model and what you did. If this project is useful to you, consider
[buying me a coffee](https://buymeacoffee.com/jpat).
