# Third-party software in the WinTAK-ICU .wpk

## FFmpeg 8.1.1

The plugin's `ffmpeg` folder holds `ffmpeg.exe`, an unmodified copy of the "essentials" build from
gyan.dev. WinTAK-ICU starts it as a separate program and does not link to it.

- License: GNU General Public License, version 3 or later. Full text in `LICENSE.txt` next to it.
  You may copy, change and share FFmpeg under that license. It comes with no warranty.
- Copyright (c) 2000-2026 the FFmpeg developers. It contains other libraries, among them x264 and
  x265. `README.txt` next to it lists them.
- Source code of FFmpeg: https://github.com/FFmpeg/FFmpeg/commit/239f2c733d
- Libraries, their versions and sources: https://www.gyan.dev/ffmpeg/builds/#libraries
- The build it comes from: https://github.com/GyanD/codexffmpeg/releases/tag/8.1.1
  (`ffmpeg-8.1.1-essentials_build.zip`)
- SHA-256 of `ffmpeg.exe`: `228d7a8556258de907fdb55f36850078ebc7680b84ec30d84ea02e99bec1d1eb`

You can replace it with your own `ffmpeg.exe`: set its path in Settings → Stream.
