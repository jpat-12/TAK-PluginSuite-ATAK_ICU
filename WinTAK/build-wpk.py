"""
Packages a Release build as a WinTAK plugin (.wpk) for WinTAK's Plugin Manager.
Called by the PackageWpk target in ICUVideoStreamer.csproj, or by hand:

  python build-wpk.py <version> <WinTAK version> <dll path> <output .wpk>

A .wpk is a zip: manifest.xml, icon.png, and the plugin under plugin/x64/ICUVideoStreamer/.
If ffmpeg/ffmpeg.exe is next to the DLL it goes in too; otherwise users set their own FFmpeg
path in Settings.
"""
import sys
import zipfile
from pathlib import Path
from xml.sax.saxutils import escape

NAME = "ICUVideoStreamer"


def main() -> None:
    if len(sys.argv) != 5:
        sys.exit(__doc__)
    version, sdk_version = sys.argv[1:3]
    dll, out = Path(sys.argv[3]), Path(sys.argv[4])
    # WinTAK rejects a DLL whose TakSdkVersion differs, so never label one build as another.
    if sdk_version.encode() not in dll.read_bytes():
        sys.exit(f"{dll} was not built for WinTAK {sdk_version}; rebuild with -p:WinTakSdkVersion={sdk_version}")

    manifest = f"""\ufeff<?xml version="1.0" encoding="utf-8"?>
<wintakPluginPackage>
  <metadata>
    <id>{NAME}</id>
    <version>{escape(version)}</version>
    <sdkVersion>{escape(sdk_version)}</sdkVersion>
    <takVariants>
    </takVariants>
    <description>WinTAK-ICU: streams a camera or the screen with FFmpeg and shares the video link and camera direction on the TAK map.</description>
    <dependencies>
    </dependencies>
  </metadata>
</wintakPluginPackage>"""

    folder = f"plugin/x64/{NAME}"
    icon = Path(__file__).resolve().parent / "assets" / "Large.png"
    ffmpeg = dll.parent / "ffmpeg" / "ffmpeg.exe"
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("manifest.xml", manifest.encode("utf-8"))
        z.write(icon, "icon.png")
        z.write(dll, f"{folder}/{NAME}.dll")
        if ffmpeg.is_file():
            z.write(ffmpeg, f"{folder}/ffmpeg/ffmpeg.exe")
        else:
            print("note: no ffmpeg.exe in this package; users set the FFmpeg path in Settings")
    print(f"WPK written: {out}")


if __name__ == "__main__":
    main()
