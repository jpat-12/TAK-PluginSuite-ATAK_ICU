#!/usr/bin/env python3
"""
Build the submission zip without WSL.

The reviewer's tooling reads the archive on Linux, so the entries have to carry
Unix metadata rather than the Windows-flavoured metadata Compress-Archive emits.
This reproduces what `zip -r` produced under WSL on a /mnt/d mount, matching the
2.5.0 archive that was accepted:

  * forward-slash paths under a single <tree>/ root
  * create_system = 3 (Unix) and create_version = 30, as Info-ZIP writes
  * 0777 permissions, which is what a DrvFs mount reports for every file
  * explicit directory entries, stored; file entries deflated
  * mtimes carried over from disk

Usage:
    python build_submission_zip.py ATAK5.6
    python build_submission_zip.py ATAK5.7
    python build_submission_zip.py ATAK5.7 --no-main-jar

Only an allowlist goes in: the files git tracks under the tree, plus
app/libs/main.jar (the ~32 MB SDK jar, which was in the accepted 2.5.0 archive and
is why these come out around 30 MB; --no-main-jar leaves it out). Nothing else in
the working folder is swept in -- not local.properties, keystores, the Gradle
cache, build output, logs or stray files. Untracked files under the tree are listed
as a warning so a source file you forgot to add is noticed, not silently shipped
or silently dropped. The script refuses to run if an allowlisted path looks like
a secret.
"""

import argparse
import fnmatch
import re
import subprocess
import sys
import time
import zipfile
from pathlib import Path

# The one untracked file the submission needs, relative to the tree.
MAIN_JAR = "app/libs/main.jar"

# Never shipped, even if tracked by mistake: the run stops so it can be fixed.
SECRET_PATTERNS = [
    "local.properties", "*.local.properties", "*.jks", "*.keystore", "*.p12",
    "*.pfx", "*.pem", "*.key", "android_keystore", "release.properties",
    "signing.properties", "secrets.properties", ".env", ".env.*", "*.env",
    "credentials.json", "token.json", "*.har",
]

# Tracked, but not part of a source submission.
EXCLUDED_SUFFIXES = {".iml", ".apk", ".zip", ".aab", ".log"}

# Info-ZIP's "made by" version, and the permissions a DrvFs mount reports.
CREATE_VERSION = 30
UNIX_SYSTEM = 3
DIR_ATTR = (0o40777 << 16) | 0x10   # 0x41ff0010, trailing bit = MS-DOS dir flag
FILE_ATTR = 0o100777 << 16          # 0x81ff0000


def plugin_version(tree: Path) -> str:
    """Read ext.PLUGIN_VERSION out of the tree's app/build.gradle."""
    text = (tree / "app" / "build.gradle").read_text(encoding="utf-8", errors="replace")
    match = re.search(r'ext\.PLUGIN_VERSION\s*=\s*"([^"]+)"', text)
    if not match:
        sys.exit(f"could not find ext.PLUGIN_VERSION in {tree}/app/build.gradle")
    return match.group(1)


def git_lines(root: Path, *args: str) -> list:
    """Run git in root and return its NUL-separated output as a list of paths."""
    try:
        out = subprocess.run(["git", "-C", str(root), *args], check=True,
                             stdout=subprocess.PIPE, stderr=subprocess.PIPE).stdout
    except (OSError, subprocess.CalledProcessError) as e:
        sys.exit(f"git failed ({e}); the allowlist comes from git, run this in the repo")
    return [p for p in out.decode("utf-8", "replace").split("\0") if p]


def looks_secret(rel: Path) -> bool:
    return any(fnmatch.fnmatch(rel.name.lower(), pat) for pat in SECRET_PATTERNS)


def allowlist(root: Path, tree_name: str, include_main_jar: bool) -> list:
    """Paths (relative to the tree) that go in the zip."""
    tracked = [Path(p) for p in git_lines(root, "ls-files", "-z", "--", tree_name)]
    rels = []
    for p in tracked:
        rel = p.relative_to(tree_name)
        if rel.suffix.lower() in EXCLUDED_SUFFIXES:
            continue
        if not (root / p).is_file():       # deleted in the working tree
            continue
        rels.append(rel)

    secrets = [r for r in rels if looks_secret(r)]
    if secrets:
        sys.exit("refusing to build: tracked files look like secrets:\n  "
                 + "\n  ".join(r.as_posix() for r in secrets))

    if include_main_jar:
        jar = root / tree_name / MAIN_JAR
        if jar.is_file():
            rels.append(Path(MAIN_JAR))
        else:
            print(f"warning: {tree_name}/{MAIN_JAR} not found; zip has no SDK jar",
                  file=sys.stderr)

    untracked = git_lines(root, "ls-files", "-z", "--others", "--exclude-standard",
                          "--", tree_name)
    if untracked:
        print("warning: untracked files under the tree are NOT included "
              "(git add them if they belong in the submission):", file=sys.stderr)
        for u in untracked:
            print(f"  {u}", file=sys.stderr)

    return sorted(set(rels), key=lambda r: r.as_posix())


def add(zf: zipfile.ZipFile, path: Path, arcname: str, is_dir: bool) -> None:
    mtime = path.stat().st_mtime
    info = zipfile.ZipInfo(arcname + "/" if is_dir else arcname,
                           date_time=time.localtime(mtime)[:6])
    info.create_system = UNIX_SYSTEM
    info.create_version = CREATE_VERSION
    if is_dir:
        info.external_attr = DIR_ATTR
        info.compress_type = zipfile.ZIP_STORED
        zf.writestr(info, b"")
    else:
        info.external_attr = FILE_ATTR
        info.compress_type = zipfile.ZIP_DEFLATED
        zf.writestr(info, path.read_bytes(), compresslevel=9)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("tree", help="ATAK5.6, ATAK5.7, ATAK5.8 or ATAK5.9")
    ap.add_argument("--no-main-jar", action="store_true",
                    help=f"leave out {MAIN_JAR} (the accepted 2.5.0 zip included it)")
    ap.add_argument("-o", "--output", help="override the output filename")
    args = ap.parse_args()

    root = Path(__file__).resolve().parent
    tree = root / args.tree
    if not tree.is_dir():
        sys.exit(f"no such tree: {tree}")

    version = plugin_version(tree)
    sdk = args.tree.replace("ATAK", "")          # ATAK5.6 -> 5.6
    out = root / (args.output or
                  f"ATAK-Plugin-ATAK_ICU-{version}-ATAK-{sdk}-civ-release.zip")

    rels = allowlist(root, args.tree, include_main_jar=not args.no_main_jar)
    files = dirs = 0

    with zipfile.ZipFile(out, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        add(zf, tree, args.tree, is_dir=True)
        dirs += 1
        # Explicit directory entries for every parent, in a stable order.
        seen = set()
        for rel in rels:
            for parent in reversed(rel.parents[:-1]):
                if parent in seen:
                    continue
                seen.add(parent)
                add(zf, tree / parent, f"{args.tree}/{parent.as_posix()}", is_dir=True)
                dirs += 1
            add(zf, tree / rel, f"{args.tree}/{rel.as_posix()}", is_dir=False)
            files += 1

    print(f"{out.name}")
    print(f"  {files} files, {dirs} dirs, {out.stat().st_size / 1_048_576:.1f} MB")


if __name__ == "__main__":
    main()
