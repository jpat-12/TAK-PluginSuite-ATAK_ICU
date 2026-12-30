# Changelog

## WinTAK-ICU 1.0.6 — 2026-12-29

Found by running 1.0.5 in WinTAK 5.6.

- **The stream ends when WinTAK closes.** It used to go on, with your camera or screen, after
  WinTAK was gone. The recording is now finished properly too. If WinTAK crashes, Windows ends
  the stream, but that recording can't be played.
- **UDP and SRT send video right after Start.** The first 31 seconds were missing, also from the
  recording, while the panel said "Streaming".
- **A typed position stays until you press the new Use GPS button.** The next GPS update used to
  replace it. The panel shows an orange dot while GPS isn't used.
- **A wrong typed position is refused**, and point and comma both work. On a German Windows,
  41.25 was read as 4125 and sent to everyone's map.
- Viewers who join late see the picture within about 2 seconds, not up to 17.
- "Choose a camera" goes away once you have chosen one.
- No password warning on UDP, which sends no password. The bitrate is right on Windows languages
  that write decimals with a comma.

## WinTAK-ICU 1.0.5 — 2026-12-28

- **Nothing to install besides the plugin.** The `.wpk` now includes FFmpeg 8.1.1, so ICU has
  video right after you restart WinTAK, also without internet. The file is about 40 MB.
- **An old FFmpeg path can't break it.** If the path in Settings is empty or wrong, ICU uses
  its own FFmpeg. A path to a working `ffmpeg.exe` still wins.
- A Release build now fails when FFmpeg is missing, instead of making a `.wpk` without video.
- FFmpeg is a separate program under the GPL, version 3. Its licence and source links are in
  the plugin's `ffmpeg` folder and in `WinTAK/THIRD-PARTY.md`.

## WinTAK-ICU 1.0.4 — 2026-12-28

- **The button is now in a group called "ICU"** on WinTAK's Home tab. The group was called
  "VISTA Tools". Your settings and the panel stay as they were.

## WinTAK-ICU 1.0.3 — 2026-12-28

- **The panel always shows what is streamed.** With Screen Share saved in Settings, the panel
  showed a camera while **Start Stream** sent the whole desktop. The box could also be changed
  during a stream. The panel and the stream now use the same source, it is locked while
  streaming, and the panel and status bar say when it is your whole screen.
- **Recording no longer stops the stream.** With cameras that send raw video, turning on
  recording ended the stream at once. The recording is now encoded. If its folder is missing,
  ICU says so before it starts.
- **Your camera is remembered.** The panel used to turn on the first camera it found. It now
  opens with the camera you chose last, and turns on no other.
- **It says when FFmpeg is missing**, and where to get it, in the middle of the panel.
- Video goes out in a colour format phones can play (4:2:0). Some cameras and all screen
  shares went out in one that many can't.
- **Stop always stops.** FFmpeg is ended if it ignores the request, and when WinTAK closes.
- Not yet run inside WinTAK.

## 3.3.10 — 2026-12-27

### ATAK-ICU, all trees
- **The ICU icon in ATAK's toolbar and tools list is now as big as ATAK's own.** It was drawn
  a fifth smaller, so it ended short of the icons beside it. The button in your marker's
  round menu uses the same icon.
- Long messages at the top of the panel wrap onto a second line and shrink to fit, instead of
  being cut off.
- Screen readers now call the round button **Stop** while a stream is running, and say when a
  recording is running.

## 3.3.9 — 2026-12-27

### ATAK-ICU, all trees
- **The power button now works from a dark screen.** Two presses with the screen dark did not
  start or stop a stream, because Android announces "screen off" only after the screen has
  faded, over a second after the press. ICU now asks Android directly.
- **Don't press too fast from a dark screen.** Android ignores a second press that comes
  before the screen has lit up, and no app can see it. The arm screen now says so.
- **The map button no longer says LIVE when nothing gets through.** The dot is amber while ICU
  connects or reconnects, and turns green with LIVE once the server has the stream. The same
  goes for streams started with the power button.
- **The panel shows a power button stream after ATAK restarts**, with Stop, instead of "Idle".
- The sound setting now says that RTMP streams carry no sound. They never have.

## 3.3.8 — 2026-12-26

### ATAK-ICU, all trees
- **ICU no longer hangs on "connecting" when a server accepts the call but never answers.**
  RTSP and RTMP wait 5 seconds for each reply, then try again, and give up with a reason after
  8 failures in a row. Stop and a network change now end a connection attempt at once. Before,
  the attempt could carry on in the background after Stop.
- **ICU no longer says LIVE when an RTMP server has refused the stream.** It waits for the
  server's answer, and shows the server's reason after 5 refusals in a row (the first retries
  take about 15 seconds). It used to say LIVE and dial about once a second without end.
- A server that takes the stream and then closes it within 10 seconds counts as a refusal too.
  MediaMTX does this when the path or login is wrong, so ICU still shows LIVE for a few seconds
  at each try, and gives up after about half a minute.
- One dropped connection is still redialed at once.
- Tested on a computer against test servers and MediaMTX 1.15.0. Not yet tried on a phone.
- **Viewers can open a stream sent over RTMP.** ICU sent the path twice, so a stream for `cam`
  was filed under `cam/cam` and the shared link found nothing. It is now filed under `cam`.
  If your server or viewers were set up for `cam/cam`, change them to `cam`, or enter `cam/cam`
  as the path in ICU to get what you had. nginx-rtmp always needs a path with two parts, like
  `live/cam`. Those did not work before and do now.
- **You can have the old map button back.** Settings > Display & power > "Status badge look"
  switches between the camera in a ring and the ICU logo used before 3.3.5. The ring stays the
  default. The logo is now the size it was meant to be and lined up under the zoom control.
  Device management and `.pref` files can set it with `classic_map_button`.

## 3.3.7 — 2026-12-26

### ATAK-ICU, all trees
- **The position data in the video now follows the standard (MISB ST 0601).** The checksum was
  the wrong kind, so a receiver that follows the standard would throw every packet away. The
  sensor name and coordinate system were sent as airspeed and aircraft name, and the version
  number was a byte too long.
- Not yet tried on a phone or in another video app.

## WinTAK-ICU 1.0.2 — 2026-12-26
- The same fix to the position data.

## 3.3.6 — 2026-12-23

### ATAK-ICU, all trees
- The "LIVE" label is centred under the map button. It sat 8 pixels too far right.

## 3.3.5 — 2026-12-23

### ATAK-ICU, all trees
- **The map button has a new icon**: a white video camera in a thin ring, made to match
  ATAK's compass and zoom buttons. It replaces the shrunken app logo.
- **The button is the right size and lined up.** ATAK enlarges widget icons by its overlay
  scaling setting but not their positions, so the old icon came out too big and off-centre,
  with the status dot on top of the lens. The button now sits centred under the zoom control.
- The dot (red when idle, green when streaming) and the "LIVE" label work as before.
- If you have dragged the button somewhere, it stays there.

## 3.3.4 — 2026-12-22

### ATAK-ICU, all trees
- **A panel broadcast can now carry on with the screen off.** Android takes the phone's
  camera from ATAK about 5 seconds after the screen goes off, so **Keep streaming when
  screen off** could never work alone. With **Power button start/stop** armed, ICU's own
  service now takes the stream over, with a short gap. It keeps going after the screen
  comes back on. As with any power-button stream, it has no KLV and stops a recording.
- Not armed: the screen no longer times out during a phone-camera broadcast, and if you
  turn it off yourself the panel says why the stream stopped.
- **The status dot on the map badge could not be saved at start-up**, so it was missing.
- The hand-over is not yet tested on a phone.

## WinTAK-ICU 1.0.1 — 2026-12-22

The ATAK trees are unchanged.

- **Marker position is right on every Windows language.** With a decimal-comma format such
  as German, the marker CoT was sent with `38,8977` as a latitude, which is not valid.
- **No marker at 0,0.** Before the first position, the camera marker was sent to everyone at
  latitude 0, longitude 0. It now waits for a position, unless you are streaming.
- **RTMPS can check the server's certificate** against a CA certificate chosen in Settings,
  and says so when it is not checking. FFmpeg cannot do this over RTSPS.
- **One build per WinTAK version** from the same source (`WinTakSdkVersion`, `WinTakDir`).
  The fixed `D:\Apps` paths are gone.
- **Release builds make the `.wpk`**, and can sign the plugin (`SignThumbprint`).
- Tests for the marker, stream URLs and settings, and a server test sheet.
- With this, WinTAK-ICU covers what the separate VideoStream plugin does. It shares the video
  on a camera marker instead of a separate video event.

## 3.3.3 — 2026-12-22

### New ATAK-ICU 5.9 tree
- **ATAK 5.9 is supported** (issue #19), built against the ATAK-CIV 5.9.0.4 SDK in
  `ATAK5.9/`. It has everything the 5.7 version has, including the device-management
  settings screen. Settings from an older ICU version carry over.
- 5.6, 5.7 and 5.8 take the same version number and have no other changes.

## 3.3.2 — 2026-12-22

### ATAK-ICU 5.6 + 5.7 + 5.8 trees
- **Power-button streaming is rebuilt to work with the screen off or the phone locked.**
  Android gives ATAK no camera in that state, so the double press is now handled by a
  small service in the plugin's own app. Turning on **Power button start/stop** opens an
  arm screen; press **Arm** once and allow the camera. It uses only standard Android, no
  maker's own features.
- An "ICU is armed" notification stays up while it waits, with **Disarm** or **Stop
  streaming** on it. The camera stays closed until a double press.
- One long vibration now means video is really leaving the phone, not only that a start
  was tried. Two mean stopped, three short mean it could not start.
- While it streams, ATAK shows the feed on your self marker, the status badge and the
  server's feed list, as for a panel broadcast.
- Only the ATAK app that was approved can send it settings, checked by package name and
  signature. If the destination changes during a stream, the stream stops.
- **Limits.** Arm again after every reboot (a notification reminds you; opening ATAK also
  does it). It cannot work with the phone fully powered off or before the first unlock
  after a reboot. USB cameras fall back to the phone's own camera. Power-button streams
  carry no KLV telemetry and cannot be recorded in the panel. Turn off the phone's own
  double-press-power shortcut.
- **Not yet tested on a phone.** Whether every phone opens the camera for the first time
  with the screen dark is still to be proven.

## 3.3.1 — 2026-12-22

### ATAK-ICU 5.6 + 5.7 + 5.8 trees
- The 3.2.1 and 3.3.0 lines are now one. 5.7 has both the device-management settings
  screen (3.3.0) and everything in 3.2.1. 5.6 and 5.8 take the same version number and
  have no other changes.
- **5.7: device management can also set the options added in 3.2.1**: power button
  start/stop, LAN viewer login, viewers over mobile data, and where recordings go.

## 3.3.0 — 2026-12-16

### ATAK-ICU 5.7 tree
- **Device management can now see and set the plugin's settings.** The APK declares
  every setting as a standard Android settings screen (`res/xml/icu_preferences.xml`):
  five sections, with titles, defaults and dropdown choices. A console such as ATLAS
  reads it from the uploaded APK and offers the admin a form; the plugin applies the
  pushed values at once, as it does an imported `.pref` file. The plugin's own Settings
  page is unchanged.
- **The settings file is renamed** to `com.atakmap.android.icu.plugin_preferences`,
  the name shape device management looks for. Existing settings move across by
  themselves on first start. `.pref` files that use the old block name,
  `icu_video_prefs`, still work. New files should use the new name
  (`ATAK5.7/docs/PREF_FILE.md`, "ATLAS and other device management").
- Fixed: an empty broadcast alias or stream path (easy to send from an admin form) no
  longer produces a nameless broadcast and a server URL ending in `/`; it falls back
  to the device callsign, as when the setting is absent.
- An orientation value that is not -1, 0, 90, 180 or 270 now means Auto instead of
  an odd angle. The camera setting also accepts `auto` for the built-in camera.

## 3.2.1 — 2026-12-16

### ATAK-ICU 5.6 + 5.7 + 5.8 trees
- **ATAK's FOV and video buttons are gone from your own radial (T-561).** While you
  broadcast, the plugin draws a sensor FOV on your self marker, and ATAK then added its
  FOV toggle and video picker to your radial. The ICU button already covers both, so
  the self radial now drops them. Other markers' radials are not changed. The buttons
  are recognised by their icon and click action; if a future ATAK changes those, the
  radial stays as ATAK built it.
- **Double-press the power button to start or stop the broadcast (T-562).** Opt-in:
  Settings → DISPLAY & POWER → **Power button start/stop** (or `power_double_press` in a
  `.pref` file). One long vibration means live, two pulses mean stopped, three short
  pulses mean it can't start (grant camera/mic access from the panel once). There is
  no confirm dialog on this path, since the screen may be off. Turn off Android's own
  double-press-power gesture (camera or custom app) or it will take the camera first.
  Meant for use with ATAK on screen (off-on leaves it there). Starting from a locked,
  dark screen depends on Android letting ATAK open the camera from behind the lock
  screen, and the broadcast keeps going with the screen off only with **Keep streaming
  when screen off** on. Not yet tested on a device.
- **Stream credentials are no longer shared.** The video link on the self marker and
  the feed registered with the TAK Server's Video Feed Manager now carry the stream URL
  without the server user name and password, and a network camera's own login is
  stripped from the URL viewers receive. If your media server needs a login to watch,
  give viewers separate read-only credentials to enter in their player.
- **On-device (LAN) RTSP server hardened.** Requests are size- and range-checked, every
  connection handles its own errors, and connections are capped at 16, so a malformed
  request can no longer crash ATAK. New optional **viewer login** (RTSP Digest) on the
  BROADCAST card when the destination is LAN; by default it stays open, as before. By
  default the server now **refuses viewers arriving over mobile data**; Wi-Fi, Ethernet,
  USB radios, mesh and VPN interfaces are unchanged. Turn on "Viewers over mobile data"
  (`lan_allow_cellular`) to restore the old behaviour.
- **A `.pref` import no longer moves a live broadcast.** If an imported file changes
  where the broadcast goes or who can reach it, the broadcast stops and the operator is
  told to review Settings and start again. Encoding-only changes still restart it.
- **RTSP push never sends the password with Basic auth.** The push connection is
  unencrypted, so a server that offers only Basic auth is refused with a clear error;
  Digest (MediaMTX's default) works as before.
- **Recordings are private by default.** New recordings go to the plugin's private
  storage (`Android/data/<ATAK package>/files/ICU Video/recordings`) and are not
  media-scanned. Set "Save recordings to → Gallery (DCIM)" (`record_to_gallery`) to keep
  the old behaviour.
- **Secrets are encrypted at rest.** The server password, SRT passphrase, LAN viewer
  password and network-camera URL are stored encrypted with an Android Keystore key.
  Values provisioned in plain text by a `.pref` file are encrypted on first load.
- **Logs are redacted.** The field diagnostic log and logcat mask URL credentials.
- New `.pref` keys: `lan_viewer_username`, `lan_viewer_password`, `lan_allow_cellular`,
  `record_to_gallery` (see `docs/PREF_FILE.md`).
- **Passwords with `#`, `@`, `:`, `/`, `?`, `%` or `+` work.** Stream and camera URLs
  percent-encode the user name and password, and a URL typed with a raw password
  (`rtsp://admin:p#ss@cam/stream1`) is re-encoded before it is parsed, so the host is no
  longer lost. A scanned password keeps a literal `+` (it used to become a space). The
  network-camera finder keeps the login encoded when it builds the camera URL, and
  logs and shared URLs drop such a login completely. The RTSP push escapes `"` and `\`
  in the user name it sends.
- Unit tests for URL redaction, RTSP request parsing, Digest auth and the interface
  policy, URL credential encoding, stream-URL/QR parsing, `.pref` settings import
  (including the shipped template) and the transport send queue (`app/src/test`).

### WinTAK-ICU
- **"Use TLS" now applies.** With it on, RTMP is sent as RTMPS and RTSP as RTSPS. For
  SRT and UDP, which have no TLS form, the stream is refused with a reason instead of
  silently going out unencrypted.
- A warning is shown while streaming when a password is sent without TLS.
- **UDP mode uses the configured address** and refuses TAK's SA/chat multicast groups
  (239.2.3.1, 224.10.10.1) and CoT ports (4242, 6969, 17012). It used to stream into
  the SA group 239.2.3.1:6969 regardless of the URL. The UDP default is now
  `udp://239.255.0.1:5004`.
- The sensor CoT never carries credentials, even ones typed into the Stream URL box.
- **SRT credentials reach the server.** They used to be appended as `?user=&pass=`,
  which MediaMTX does not read for SRT. They now go into the MediaMTX stream id
  (`streamid=publish:path:user:pass`), percent-encoded like the RTSP and RTMP forms.
  Streaming refuses, with a reason, an SRT URL with credentials but no stream id, and an
  SRT user name or password containing `:`.
- The `%TEMP%` FFmpeg command file has credentials masked and is deleted when the
  stream stops; FFmpeg error lines shown in the status are masked too.

### Repo
- `build_submission_zip.py` packs only an allowlist: git-tracked files of the tree plus
  `app/libs/main.jar` (`--no-main-jar` to omit). It refuses to run if a tracked file
  looks like a secret, and lists untracked files instead of sweeping them in. The
  Gradle cache is no longer included (`--no-gradle-cache` is gone).

## 3.2.0 — 2026-11-10

### ATAK-ICU 5.6 + 5.7 + 5.8 trees
- **Provision every setting with an ATAK `.pref` file.** The QR code fills in only the
  stream URL. A standard ATAK preference file with an `icu_video_prefs` block can now
  set every field on the BROADCAST, VIDEO (both the LAN and the Server profile) and
  DISPLAY & POWER cards. Use the Import Manager, a data package or MDM, the same as
  for ATAK's own `.pref` files. The plugin applies an import at once, with no ATAK
  restart. A live broadcast restarts with the new settings, the same as Settings →
  Save. Template: `ATAK5.x/docs/icu-settings-template.pref`; key reference:
  `ATAK5.x/docs/PREF_FILE.md`.
- **Camera preview without broadcasting.** When the panel is open and not live, a
  **Start preview** button on the preview area shows the active camera, framed and
  rotated exactly as it would be broadcast. It works with the phone camera, a USB
  camera or a network camera. Nothing leaves the device: no stream, no audio, no CoT.
  While the preview runs, the button reads **Stop preview**. Tapping Broadcast goes
  live from the preview. Closing the panel stops the preview. Snapshot and Record
  still need a live broadcast.
- Settings are now read tolerantly. A value stored with the wrong type (for example a
  number written as text in a hand-made `.pref`) is converted, or falls back to its
  default, and no longer stops the plugin from loading.

## 3.1.2 — 2026-09-15

### All trees
- **The 5.6 tree is synced to 3.1.2** — it had been parked at the 2.5 era.
  It is now a copy of the 5.7 tree with the single source difference 5.6
  requires (`ConnectionEntry` still lives under `com.atakmap.android.video`
  there), so every 3.x feature and fix below applies to 5.6 fleets too.

### ATAK-ICU 5.6 + 5.7 + 5.8 trees
- **Local recordings no longer pause when the network chokes.** Transports were
  fed synchronously on the encoder's drain thread, so a blocking socket write on
  a congested link stalled the encoder, froze the GL stage, and baked real
  capture gaps into the on-device MP4 — the field symptom was every operator's
  recording "pausing like it was buffering", regardless of record-quality
  setting. Every transport now runs behind its own bounded queue + sender
  thread (`serve/AsyncTransport`): when the network can't keep up, the STREAM
  drops frames (resuming on a clean keyframe/GOP boundary) while capture,
  recording, and other transports keep running at full rate. The recorder is
  also fed before the serve layer in the pipeline callbacks.
- **Audio can no longer drift out of sync in recordings.** AAC timestamps came
  purely from the mic's running sample count; a buffer overrun on a loaded
  device silently lost samples and let the audio clock fall progressively
  behind the video's (camera-clock) timestamps. The sample clock is now
  anchored to the monotonic clock and resyncs forward when it lags >150 ms, so
  lost audio lands as a small gap where the loss happened instead of growing
  lip-sync error. Resyncs are noted in `ICU Video/logs/icu-diag.log`.
- **Recordings now save to `DCIM/ICU Video`** and are media-scanned on save, so
  they appear in the photo album immediately as their own segregated "ICU
  Video" album (previously `atak/ICU Video`, which gallery apps don't index).
  Diag logs stay under `atak/ICU Video/logs`.
- **LAN viewers now get audio.** The on-device RTSP server grows the same
  RFC 3640 AAC track the server-push side has always had (`trackID=2`,
  advertised only while mic audio is on) — previously the LAN broadcast was
  silent video and only server-push viewers heard the operator. Video and KLV
  track ids are unchanged, so existing viewers are unaffected.

## 3.1.1 — 2026-08-27

### ATAK-ICU 5.7 tree
- Fixed: with a network camera on the LAN destination, the self-marker video
  detail advertised the phone's re-served copy, so the video crossed the radio
  mesh twice (camera→phone, phone→viewer) plus a re-encode — receiving EUDs saw
  the stream cut in and out. The camera's own RTSP URL is advertised instead;
  viewers pull one mesh hop straight from the source. (Each direct viewer opens
  its own session on the camera — large viewer counts belong on the re-served
  copy or the Server destination.) Server mode is unchanged.

## 3.1.0 — 2026-08-26

### ATAK-ICU 5.7 tree
- **Network (IP) cameras as a capture source.** "Network camera (RTSP)" joins the
  camera picker: the plugin pulls the camera's H.264 stream (RTSP, TCP-interleaved —
  one TCP flow, the right shape for a radio mesh), decodes it, and feeds it through
  the same GL/encoder pipeline as the built-in cameras — so per-destination profiles,
  quality settings, HQ recording, FOV, and both LAN/Server destinations all apply to
  a remote camera unchanged. Field-verified against a MOHOC behind a Silvus 4200
  (camera on a different /24 across the mesh). Credentials ride the URL
  (`rtsp://user:pass@…`); camera audio is ignored (phone mic remains the audio
  source); H.264 only.
- **Camera auto-discovery.** A "Find camera on network" button resolves the URL so
  it doesn't have to be hand-typed: ONVIF WS-Discovery + SSDP multicast probes (cross
  subnets on a bridged mesh), a port-554 sweep of the local /24, and a DESCRIBE sweep
  of ~17 known vendor paths per discovered host. Typing just an IP and tapping Find
  resolves the full URL too; auth-protected cameras are reported with a prompt.
- **Persistent diagnostic log** at `<atak>/ICU Video/logs/icu-diag.log` (512 KB cap,
  one rotation): broadcast start/stop, every RTSP exchange with response codes,
  decoder configs, timeouts. Diagnosable field runs with no adb attached — which is
  the norm when the phone's USB port is feeding an ethernet radio.
- Fixed: restarting a network-camera broadcast failed with "SETUP failed: 501" — the
  RTSP client reused the previous run's Session id on the new connection (and the
  camera refused the stale session); per-session state now fully resets, and stop
  sends a proper TEARDOWN.

## 3.0.0 — 2026-08-25

### ATAK-ICU 5.7 tree
- **Per-destination camera settings.** LAN and Media Server each keep their own
  persistent capture/encode profile (resolution, fps, bitrate, camera, rotation,
  keyframe interval, mic audio); the settings dialog swaps the VIDEO fields as
  the Destination picker flips, and an upgrade seeds both profiles from the old
  flat settings.
- **Quick-bar rework.** Broadcast / Record / LAN⇄Server toggle / Blackout. The
  toggle flips destination in one tap (restarting a live stream onto the new
  destination); snapshot moved to the self-marker radial only. Buttons resized
  so all four fit a 1080p phone.
- **Record at a different quality than the stream.** New "Record resolution" /
  "Record frame rate" settings spin up a second on-demand H.264 encoder — e.g.
  stream 720p15 over a constrained link while the local file gets 1080p30.
  Device-verified: 960x720@15 stream alongside a 1440x1080@30 / 4.4 Mbps file.
- **Recordings moved to `<internal storage>/atak/ICU Video`** so they're
  visible to normal file browsers.
- **"Auto — match ATAK" orientation** (new default): capture rotation follows
  the host's display orientation, including ATAK's force-portrait/landscape
  setting; a mid-broadcast flip restarts the stream in the new orientation.
- **Map status badge is actually tappable**: hit box widened past the icon
  bitmap and across the dot/LIVE label; overlay widgets no longer swallow taps.
- **tools/icu-qr-generator.html** — offline, self-contained page that generates
  the server-provisioning QR (server/port/credentials only; every device keeps
  its callsign-derived alias and stream path).

### ATAK-ICU features (both 5.6 and 5.7 trees)
- **The broadcast survives a network change.** Switching Wi-Fi to LTE, or hopping
  between APs, used to end the stream permanently and say nothing: the outbound
  socket is bound to an address the device no longer owns, TCP has no idea its
  interface went away, and neither push transport had any reconnect path. The
  encoder kept running, the transports kept writing into dead sockets, and the
  pane kept reporting `LIVE` while no viewer received anything.
  - A new `util/NetworkMonitor` watches the default network via
    `ConnectivityManager` and reports real moves, debounced by 1.5s so the churn
    of a handover doesn't trigger a dial over a network that is about to be
    replaced.
  - Both push transports now redial on an exponential backoff (1s doubling to a
    15s cap, 8 attempts, roughly a minute of grace) and only report a terminal
    `failureReason` once they give up. The attempt count resets whenever the
    network moves again. RTSP auth failures still fail fast, since a rejected
    credential will be rejected identically on every retry.
  - Redials also cover a connection lost without a network change, e.g. the media
    server restarting. `RtmpPublisher` and `RtspPusher` now record *why* a write
    failed instead of silently closing, and the transports poll that to trigger a
    dial rather than dropping frames for the rest of the broadcast.
  - The pane shows `Reconnecting…` with the live dot off during the gap, instead
    of a confident `LIVE` over a connection that does not exist.
  - On LAN the advertised URL embeds the device's own IP, which the change
    invalidates. It is now re-derived and pushed out on the self marker via
    `SelfMarkerFov.setUrl`, so peers get a working link within one FOV refresh.
- **Known limitation:** viewers already connected over the old interface still
  have to reconnect themselves. That half of the connection is theirs, and
  nothing on the broadcasting side can repair it.
- **Local MP4 recording.** The Record button now works: it muxes the broadcast's
  own encoded H.264 (plus the AAC track when mic audio is on) into
  `ATAK ICU/recordings/ICU_<timestamp>.mp4` under ATAK's external files directory. It
  attaches to the running capture pipeline as a second sink rather than opening a
  second camera/encoder, so recording costs nothing beyond the mux and the file
  matches what viewers saw frame-for-frame. Consequences, by design: recording
  requires an active broadcast, it starts at the first keyframe after the tap (up
  to one GOP later — MP4 can't open mid-GOP), and stopping or reconfiguring the
  broadcast finalizes the file. The button shows a live `REC m:ss` elapsed readout
  and turns red while recording.
- **Blackout button in the operator pane**, next to Broadcast / Record / Snapshot.
  Previously blackout was reachable only from the self-marker radial's **BLK/OUT**
  button; it now sits in the pane's quick-action rail as well. Same behavior: the
  screen is painted black at minimum brightness with the app still foreground, so
  capture keeps running, and a tap anywhere wakes it.

### ATAK-CIV 5.7 target
- **New `ATAK5.7/` tree** — ATAK-ICU 2.5.0 ported to the ATAK-CIV 5.7.0.7 SDK.
  `ATAK5.6/` is left in place, still building against 5.6.0. Both `civDebug` and
  `civRelease` build clean on 5.7; runtime behavior is unverified on a 5.7 device.
- **`ConnectionEntry` moved packages.** 5.7 drops the
  `com.atakmap.android.video.ConnectionEntry` shim; `share/VideoConnectionPublisher`
  now imports `gov.tak.api.video.ConnectionEntry`. This was the only source change
  the SDK bump required.
- Gradle wrapper 8.13 → 8.14.3, matching the 5.7 SDK samples. AGP 8.13.0,
  `compileSdk 36`, Java 17, `minSdk 21` / `targetSdk 34` all unchanged.
- `sdk.path` for 5.7 must point at the **inner** nested SDK directory; see
  `ATAK5.7/local.properties.example`.

## 2.5.0 — 2026-08-06

USB camera support, in-band KLV telemetry, and a set of capture fixes — two of
which were silently degrading every stream.

### Capture sources
- **USB / UVC webcams as a video source.** A plugged-in USB camera can now feed
  the encoder, via a non-rooted USB-host driver (`com.herohan:UVCAndroid`), for
  the common case where Android doesn't surface the device through Camera2 at all.
- **External cameras auto-detected in the picker** when the OS *does* expose them
  through Camera2 as `LENS_FACING_EXTERNAL`.
- **Automatic fallback to the built-in camera** when a USB source never appears,
  loses permission, or is unplugged mid-stream — the broadcast keeps running
  instead of ending. A feed watchdog also covers the silent case where a UVC
  device accepts `startPreview` and then delivers no frames, which raises no error.

### TAK / CoT integration
- **MISB ST 0601 KLV telemetry** (position, heading, real IMU pitch/roll, FOV)
  emitted at 1 Hz on its own RTP track, mirroring the WinTAK `KlvService` cadence.
  Carried on the LAN RTSP transport as `trackID=1`; players that only set up the
  video track are unaffected.

### Fixes
- **The stream no longer loses field of view.** Capture-size selection could fall
  back to 16:9 on any failure, with nothing logged, so on a 4:3 sensor every
  viewer received a vertically cropped frame and the fallback was
  indistinguishable from a correct choice. The full-FOV aspect is now derived
  from the camera itself and resolution is purely a height budget.
- **The preview now matches what's broadcast.** The preview surface was left at
  the pane's shape, so Camera2 center-cropped it and the operator saw a narrower
  view than viewers did.
- **KLV telemetry actually sends.** Every packet was being dropped by
  `NetworkOnMainThreadException` — the 1 Hz emitter ran its socket write on the
  UI thread.
- **Switching cameras while live works.** `CameraDevice.close()` is asynchronous,
  so the restart reopened before the previous device had released.
- **Preview no longer freezes** when the capture session is rebuilt while an
  earlier configuration is still in flight.

### Housekeeping
- **ABI filters restored and unified** — `armeabi-v7a`, `arm64-v8a`, `x86`,
  `x86_64`. Now that the plugin ships native code, these decide which devices can
  install it; the APK path had drifted to arm64-only during the P2P spike.
- **R8 keep rules for `org.webrtc`.** Its native code resolves classes by literal
  name through JNI, so minification renaming them aborts the host process with
  `SIGABRT` rather than throwing.
- The Phase 0 WebRTC probe is debug-only. It confirmed libwebrtc loads inside
  ATAK's plugin classloader and `PeerConnectionFactory` constructs.

## 2.4.0 — 2026-07-31

### Streaming & encoding
- **Stream rotation is now baked into the encoded pixels** via a GL stage between
  camera and encoder — raw H.264 over RTSP carries no rotation metadata, so
  viewers previously saw the wrong orientation.
- **Optional microphone audio** as a second AAC RTP track.
- **Native-aspect capture** so the stream isn't forced to 16:9.
- Audio on by default.

### TAK / CoT integration
- **FOV wedge range is configurable** (default 100 m).
- FOV clears on stop.

## 2.3.9 — 2026-07-28

### Fixes
- **Fixed an RTSP publish drop.**
- Added auth status reporting, feed credentials, and connection diagnostics.

## 2.2.8 — 2026-07-25

This release consolidates the 1.4.x → 2.2.x line: the plugin gained full
self-marker FOV broadcasting, TAK Server video-feed publishing, a redesigned
in-panel UI, and a hardened streaming/encoding path.

### TAK / CoT integration
- **Broadcast FOV from the operator's skittle.** The camera field-of-view wedge
  is carried on the operator's own self CoT (not a separate sensor marker), aimed
  by live compass heading, so peers see where the camera is pointing.
- **Configurable FOV refresh rate** with a forced self-report, so the wedge
  tracks the camera promptly instead of waiting on ATAK's stationary report
  interval (default 3s).
- **Radial-menu controls on the self marker** — start/stop broadcast and a
  dedicated **BLK/OUT** (blackout) button.
- **Publish the stream to the TAK Server Video Feed Manager** (`/Marti/vcm`) so
  it appears in the server's video feed list for other clients.
- **Callsign-based stream identity** — stream name, alias, and feed id default to
  the operator's callsign so two operators no longer collide on the same path.

### Streaming & encoding
- **Near-live playback:** force a ~1–2s keyframe cadence so browser/HLS players
  stay close to live instead of buffering 30–60s behind.
- **Real bitrate cap:** encode in CBR so the wire rate holds near the configured
  value on motion instead of overshooting (~80% on the default VBR) — important
  for a metered cellular budget. Default tuned to the 720p/30/2500 kbps profile.
- **RTSP Digest authentication** (username/password) for servers such as MediaMTX
  that require it, plus a show-password toggle in settings.
- **Blackout mode** — a fake screen-off that keeps the camera/encoder alive so the
  feed doesn't drop when the operator darkens the screen.
- **Screen-off streaming toggle** with a wake lock.

### UI
- **Settings redesigned as an in-panel page** with a back button (replacing the
  modal dialog), with a consistent design system (surfaces, spacing, typography).
- **Collapsible settings sections** with dropdown carets.
- **Dropdown fields now show a caret** so they read as pickers, not text inputs.
- **Home HUD reworked** to match the settings design system.
- **Aspect-correct camera preview** — the preview rotates and center-crops to fill
  its pane while preserving the source aspect ratio (no more stretched video).
- Removed the floating endpoint-URL overlay that sat over the live preview.

### Fixes
- **Self-marker no longer corrupts** — stopped writing local FOV metadata onto the
  self marker, which previously broke "lock on self" and left the FOV stuck on.
- **Fixed the Marti `/vcm` publish URL** (host-only base, single path segment).

### Housekeeping
- Removed the stale `ATAK/` directory left over from the `ATAK5.6` rename.
- Expanded `.gitignore` (secrets, IDE files, SDK jars, build output).
- Added a support link to the README.
