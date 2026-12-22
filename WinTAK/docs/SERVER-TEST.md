# Server test: OpenTAKServer and TAK Server

About an hour. Run it once per server type and fill in the result column. Use a test server and a made-up callsign.

**You need:** a Windows PC with WinTAK, this plugin and FFmpeg; a media server (MediaMTX comes with OpenTAKServer and with infra-TAK); an ATAK phone on the same TAK server and channel as the viewer.

| # | Do this | Pass when | OpenTAKServer | TAK Server |
|---|---|---|---|---|
| 1 | Start WinTAK with no GPS and open the pane | No camera marker shows up near 0,0 on the phone | | |
| 2 | Set a position (GPS or manual) | Camera marker appears on the phone in the right place within 10 s | | |
| 3 | Move the heading slider | The view cone turns on the phone | | |
| 4 | Stream camera over RTSP, user name and password set | Status says "Streaming" and warns the password is sent without TLS | | |
| 5 | Tap the marker's video on the phone | Picture within 10 s. The link shown has no password in it | | |
| 6 | Stream over RTMPS with the server's CA certificate set | Streams; no certificate note in the status | | |
| 7 | Same, with a *different* CA certificate | Streaming fails. If it works, the check is broken: stop and report it | | |
| 8 | Stream over SRT (`srt://server:8890?streamid=publish:test`) | Picture on the phone. On ATAK, the camera data (KLV) moves with the slider | | |
| 9 | Pull the network cable for 30 s | Status shows the stream ended. Start works again once the network is back | | |
| 10 | Stop, then close WinTAK | Marker goes stale after about a minute. No `ffmpeg.exe` left in Task Manager | | |
| 11 | Set Windows to German regional format, repeat 2 | Marker is still in the right place | | |

Write down: WinTAK version, plugin version, server and media server versions, FFmpeg version, and the delay from camera to phone in step 5.

If viewers need a login to watch, they type it in themselves: the shared link never carries one.
