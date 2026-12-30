# Provisioning ATAK-ICU with a `.pref` file

Use a standard ATAK preference file to set ATAK-ICU's settings: every field on the
**BROADCAST**, **VIDEO** and **DISPLAY & POWER** cards. The QR code fills in only the
stream URL. A `.pref` file sets everything, and it travels the same way as any other
ATAK preference file:

- **Import Manager:** Import → Local SD → select the file.
- **Data package:** put the `.pref` file in the package.
- **MDM:** push it to the device the way you push ATAK's own `.pref` files.

When the import finishes, the plugin loads the new values at once. You do not need to
restart ATAK. If a broadcast is live and the file changes only how it is encoded (for
example resolution or bitrate), the plugin restarts it with the new settings, the same
as tapping **Save** in Settings. If the file changes **where the broadcast goes or who
can reach it** (destination, protocol, server, port, path, credentials, camera source,
or the LAN viewer settings), the plugin **stops** the broadcast instead and tells the
operator, who reviews the settings and starts it again. If the Settings page is open,
it closes, so its old values cannot overwrite the import.

Start from [`icu-settings-template.pref`](icu-settings-template.pref).

## File format

```xml
<?xml version='1.0' standalone='yes'?>
<preferences>
  <preference version="1" name="com.atakmap.android.icu.plugin_preferences">
    <entry key="server_host" class="class java.lang.String">10.0.0.5</entry>
    <entry key="server_port" class="class java.lang.Integer">8554</entry>
  </preference>
</preferences>
```

- The block name **must** be `com.atakmap.android.icu.plugin_preferences`. ATAK writes
  each block into its own settings file of that name, and the plugin reads its settings
  from there.
- The name before 3.3.0, `icu_video_prefs`, **still works**. The plugin moves any value
  written under that name into the current file. Use the new name in new files.
- The file can also hold ATAK's own blocks (for example `com.atakmap.app_preferences`
  or `cot_streams`), so one file can set up ATAK and ICU together.
- **Every entry is optional.** A key that the file leaves out keeps its value on the
  device.
- An empty entry (`<entry ...></entry>`) sets that value to empty. To keep a value,
  delete its entry.
- Use the `class` shown below. If you write a number or a true/false value as
  `class java.lang.String`, the plugin still converts it (`"30"` → 30,
  `"true"` → true). If it cannot convert the value, the plugin uses the default for
  that setting. A bad entry never stops the plugin.
- ⚠️ The reverse case fails in ATAK, not in the plugin. If an entry says
  `class java.lang.Integer` (or `Long` or `Float`) and its value is not a number,
  ATAK's importer stops at that entry, and **the entries after it are not applied**.
  If you are not sure of a value, use `class java.lang.String`.
- For characters that XML or ATAK do not allow, use ATAK's escapes: `"` `"`,
  `'` `'`, `<` `<`, `>` `>`, `&` `&`.

## Keys

Type: **S** = `class java.lang.String`, **I** = `class java.lang.Integer`,
**B** = `class java.lang.Boolean`.

### BROADCAST

| Key | Type | Values | Default |
|---|---|---|---|
| `destination` | S | `LAN` (phone serves RTSP), `SERVER` (push to a media server) | `SERVER` |
| `push_protocol` | S | `RTSP`, `RTMP`, `SRT` | `RTSP` |
| `server_host` | S | host name or IP of the media server | empty |
| `server_port` | I | port | default port of the protocol (RTSP 8554, RTMP 1935, SRT 8890) |
| `username` | S | server user name | empty |
| `password` | S | server password | empty |
| `srt_passphrase` | S | SRT passphrase | empty |
| `alias` | S | name that viewers see. Empty = device callsign | device callsign |
| `stream_path` | S | server stream path. Empty = device callsign | device callsign (URL-safe) |

⚠️ **Do not put `alias` or `stream_path` in a file for many devices.** If you leave
them out, each device uses its own callsign. If two devices use the same path, each
one overwrites the other's stream. This is the same rule as the QR code.

⚠️ **Never set `feed_uuid`.** The plugin makes this value itself, one for each device.

The server user name and password are used only to publish. They are never put in the
CoT on the self marker or in the TAK Server feed list. If the media server also needs a
login to watch, give viewers separate read-only credentials to enter in their player.

### LAN (the phone's own RTSP server)

| Key | Type | Values | Default |
|---|---|---|---|
| `lan_viewer_username` | S | viewer user name; empty = no login | empty |
| `lan_viewer_password` | S | viewer password (RTSP Digest auth) | empty |
| `lan_allow_cellular` | B | `true` = also accept viewers over mobile data | `false` |

With a viewer login set, each viewer enters it in their own video player
(`rtsp://user:pass@<phone-ip>:8554/live`); the login is never shared in CoT. By default
the phone refuses viewers that reach it over a mobile-data interface, because a cellular
address can be reachable from the internet.

### VIDEO, one profile for each destination

Each key below exists twice: once with `.LAN` and once with `.SERVER` at the end (for
example `fps.LAN` and `fps.SERVER`). The plugin uses the profile of the current
destination. If a key with a suffix is not set, the plugin uses the key without the
suffix (for example `fps`), and then the default.

| Key | Type | Values | Default |
|---|---|---|---|
| `resolution.<DEST>` | S | `P480`, `P720`, `P1080` (also `480p`, `720`, …) | `P720` |
| `fps.<DEST>` | I | `15`, `24`, `30` | `30` |
| `bitrate.<DEST>` | I | kbps | `2500` |
| `rotation.<DEST>` | I | `-1` Auto (match ATAK), `0` Portrait, `270` Landscape, `180` Reverse Portrait, `90` Reverse Landscape | `-1` |
| `front_camera.<DEST>` | B | `true` = front camera, `false` = rear camera | `false` |
| `camera_id.<DEST>` | S | `auto` (or empty) = built-in camera, chosen by `front_camera`; `usb` = USB/UVC camera; `network` = network camera (`net_camera_url`). A Camera2 id is specific to one device model. | `auto` |
| `keyframe_sec.<DEST>` | I | `1`, `2`, `4` | `2` |
| `stream_audio.<DEST>` | B | `true` = send microphone audio (RTSP only; RTMP streams carry no sound) | `true` |

### VIDEO, shared by both destinations

| Key | Type | Values | Default |
|---|---|---|---|
| `net_camera_url` | S | RTSP URL of the network camera (`rtsp://user:pass@host:554/path`) | `rtsp://172.20.1.1:554/stream1` |
| `record_height` | I | `0` (same as the stream), `480`, `720`, `1080` | `0` |
| `record_fps` | I | `0` (same as the stream), `15`, `24`, `30` | `0` |
| `fov_refresh_sec` | I | seconds, minimum 1 | `3` |
| `fov_range_m` | I | metres, minimum 1 | `100` |
| `record_to_gallery` | B | `true` = save recordings to `DCIM/ICU Video` (gallery); `false` = the plugin's private storage | `false` |

### DISPLAY & POWER

| Key | Type | Values | Default |
|---|---|---|---|
| `show_status_widget` | B | `true` = show the live-status badge on the map | `true` |
| `classic_map_button` | B | `true` = draw that badge as the ICU logo, as before 3.3.5; `false` = camera in a ring | `false` |
| `stream_screen_off` | B | `true` = keep streaming when the screen is off | `false` |
| `power_double_press` | B | `true` = double-press the power button to start/stop the broadcast (vibrates). The user must also press **Arm** once on the phone; a file cannot do that for them | `false` |

## ATLAS and other device management

From 3.3.0 the plugin **declares** its settings, so a device-management console can
offer them to an admin without anyone writing a `.pref` file by hand. The declaration
is a standard Android settings screen, `res/xml/icu_preferences.xml`, inside the APK.
The plugin never shows that screen; its own Settings page is unchanged.

- **ATLAS** reads the declaration from the uploaded APK, shows the five sections
  (BROADCAST, VIDEO — LAN profile, VIDEO — Media Server profile, VIDEO — both
  destinations, DISPLAY & POWER), and pushes the admin's values to ATAK. The plugin
  applies them at once, the same as an imported `.pref` file.
- ATLAS finds the plugin's settings file because its name is shaped like
  `a.b.c_preferences`. That is why the name changed in 3.3.0. ⚠️ Do not rename it
  again: a name that does not match makes ATLAS write into ATAK's own settings, which
  the plugin never reads.
- The declaration gives each setting a type. Fixed choices (frame rate, orientation,
  keyframe interval, record resolution and frame rate) are dropdowns, so ATLAS writes
  them as text, for example `"30"`. The plugin converts them, as described under
  *File format*.
- Leave **alias** and **stream path** empty in a policy for many devices. Each device
  then uses its own callsign.
- `feed_uuid` is not declared. The plugin keeps it to itself.

If you add a setting to the plugin, add it to `PrefKeys`, `Prefs`,
`res/xml/icu_preferences.xml` and this document, with the same default in each.

## Security

A `.pref` file stores `password`, `srt_passphrase`, `lan_viewer_password` and
credentials in `net_camera_url` as plain text. The Import Manager also keeps a copy of
the file in ATAK's `config/prefs` folder. Treat the file the same as the QR code or a
data package that holds server credentials.

On the device, the plugin encrypts those values with a key held in the Android Keystore
as soon as it loads them. A preference export from ATAK therefore carries them
encrypted, and they cannot be read on another device: provision credentials from the
original `.pref` file, not from an export.
