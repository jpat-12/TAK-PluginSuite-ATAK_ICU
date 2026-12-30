"""
Packages a Release build as a WinTAK plugin (.wpk) for WinTAK's Plugin Manager.
Called by the PackageWpk target in ICUVideoStreamer.csproj, or by hand:

  python build-wpk.py <version> <WinTAK version> <dll path> <output .wpk>

A .wpk is a zip: manifest.xml, icon.png, and the plugin under plugin/x64/ICUVideoStreamer/.
FFmpeg goes in too, with its licence, so users install nothing else. Get it once with
`python get-ffmpeg.py`. Without it, or with a different build of it, this script fails.
"""
import hashlib
import sys
import zipfile
from pathlib import Path
from xml.sax.saxutils import escape

NAME = "ICUVideoStreamer"
# ffmpeg.exe from the archive pinned in get-ffmpeg.py. Change both together.
FFMPEG_SHA256 = "228d7a8556258de907fdb55f36850078ebc7680b84ec30d84ea02e99bec1d1eb"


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

    here = Path(__file__).resolve().parent
    folder = f"plugin/x64/{NAME}"
    icon = here / "assets" / "Large.png"
    ffmpeg = here / "ffmpeg"
    for name in ("ffmpeg.exe", "LICENSE.txt", "README.txt"):
        if not (ffmpeg / name).is_file():
            sys.exit(f"{ffmpeg / name} is missing; run: python get-ffmpeg.py")
    if hashlib.sha256((ffmpeg / "ffmpeg.exe").read_bytes()).hexdigest() != FFMPEG_SHA256:
        sys.exit(f"{ffmpeg / 'ffmpeg.exe'} is not the pinned build; run: python get-ffmpeg.py")
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("manifest.xml", manifest.encode("utf-8"))
        z.write(icon, "icon.png")
        z.write(dll, f"{folder}/{NAME}.dll")
        # AppSettings.BundledFfmpegPath looks here. The GPL asks for the licence and the source
        # links to travel with the exe.
        z.write(ffmpeg / "ffmpeg.exe", f"{folder}/ffmpeg/ffmpeg.exe")
        z.write(ffmpeg / "LICENSE.txt", f"{folder}/ffmpeg/LICENSE.txt")
        z.write(ffmpeg / "README.txt", f"{folder}/ffmpeg/README.txt")
        z.write(here / "THIRD-PARTY.md", f"{folder}/ffmpeg/THIRD-PARTY.txt")
    print(f"WPK written: {out}")


if __name__ == "__main__":
    main()
