# Server test: OpenTAKServer and TAK Server

About an hour. Run it once per server type and fill in the result column. Use a test server and a made-up callsign.

**You need:** a Windows PC with WinTAK and this plugin, and no other FFmpeg; a media server (MediaMTX comes with OpenTAKServer and with infra-TAK); an ATAK phone on the same TAK server and channel as the viewer.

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
| 12 | Turn on Screen Share in Settings, save, restart WinTAK, open the pane | Screen Share is ticked and the camera stays off. Start says you are sharing your whole screen | | |
| 13 | While streaming, try to change the camera or Screen Share | Both are greyed out | | |
| 14 | Turn on recording and stream a camera | The stream keeps running, and the MP4 plays after Stop | | |
| 15 | Choose the second camera, restart WinTAK, open the pane | The second camera is selected. The first never turns on | | |
| 16 | Close WinTAK while streaming and recording. Repeat, but end WinTAK in Task Manager | Both times the stream ends and no `ffmpeg.exe` is left. After the normal close, the MP4 plays | | |
| 17 | On a PC with no internet and no FFmpeg, install the `.wpk` as a normal user, restart, open the pane | The camera picture shows. Nothing asks for FFmpeg | | |
| 18 | In Settings → Stream, set the FFmpeg path to a file that doesn't exist, save, start a stream | It streams. Settings says it uses the FFmpeg that comes with ICU | | |
| 19 | Start a UDP and then an SRT stream | Picture within 5 s, not after half a minute | | |
| 20 | With GPS on, type a position and press Apply Location. Wait a minute, then press Use GPS | The marker stays at the typed position, then goes back to the GPS one | | |
| 21 | Type latitude 95, then `abc` | Refused with a reason. The marker doesn't move | | |

Write down: WinTAK version, plugin version, server and media server versions, FFmpeg version, and the delay from camera to phone in step 5.

If viewers need a login to watch, they type it in themselves: the shared link never carries one.
