"""
Downloads the FFmpeg build that ships inside the .wpk into ffmpeg/ (git-ignored):

  python get-ffmpeg.py

It is pinned: the archive must match the SHA-256 below, so every release has the same FFmpeg
the plugin was tested with. To move to a newer one, change these three values and FFMPEG_SHA256 in
build-wpk.py together, run the tests with ICU_TEST_FFMPEG set, and update THIRD-PARTY.md.
"""
import hashlib
import sys
import urllib.request
import zipfile
from pathlib import Path

VERSION = "8.1.1"
SHA256 = "6f58ce889f59c311410f7d2b18895b33c03456463486f3b1ebc93d97a0f54541"
URL = ("https://github.com/GyanD/codexffmpeg/releases/download/"
       f"{VERSION}/ffmpeg-{VERSION}-essentials_build.zip")
# archive member -> file in ffmpeg/. The licence and README (library versions) must ship too.
FILES = {"bin/ffmpeg.exe": "ffmpeg.exe", "LICENSE": "LICENSE.txt", "README.txt": "README.txt"}


def main() -> None:
    folder = Path(__file__).resolve().parent / "ffmpeg"
    folder.mkdir(exist_ok=True)
    archive = folder / "download.zip"
    print(f"downloading {URL}")
    try:
        digest = hashlib.sha256()
        with urllib.request.urlopen(URL, timeout=60) as r, open(archive, "wb") as f:
            while chunk := r.read(1 << 20):
                digest.update(chunk)
                f.write(chunk)
        if digest.hexdigest() != SHA256:
            sys.exit(f"wrong checksum {digest.hexdigest()}; nothing was unpacked")
        with zipfile.ZipFile(archive) as z:
            for member, name in FILES.items():
                (folder / name).write_bytes(z.read(f"ffmpeg-{VERSION}-essentials_build/{member}"))
                print(f"{folder / name}")
    finally:
        archive.unlink(missing_ok=True)


if __name__ == "__main__":
    main()
