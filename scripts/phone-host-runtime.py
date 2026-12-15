#!/usr/bin/env python3
"""Prepare the phone host assets: Node.js for Android/AArch64 and the first-agent server bundle.

assets/phone-node.tar.gz          bin/node and the shared libraries it needs, from pinned Termux packages
assets/first-agent-phone.tar.gz   first-agent's self-contained server and web UI (scripts/build-phone-bundle.mjs
                                  in the first-agent repository), copied when FIRST_AGENT_PHONE_BUNDLE is given
assets/phone-host.json            versions and SHA-256 of both archives; the app re-extracts when they change

The app runs node through /system/bin/linker64 with LD_LIBRARY_PATH pointing at lib/, the same way it runs Codex.
"""
from hashlib import file_digest
from io import BytesIO
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tarfile
from tempfile import TemporaryDirectory

REPO = "https://packages.termux.dev/apt/termux-main/pool/main/"
PREFIX = Path("data/data/com.termux/files/usr")
NODE_VERSION = "24.24.0"
PACKAGES = {
    "nodejs-lts": ("n/nodejs-lts/nodejs-lts_24.24.0-1_aarch64.deb", "b7c171b8f490714933be33d522877fd933c49383e75646bb362019b2154a8678"),
    "libc++": ("libc/libc++/libc++_30_aarch64.deb", "53d0b84a7ba7459024257cb94d5b136fe13ef858567f65a8064b35950799f2ca"),
    "openssl4": ("o/openssl/openssl_1:4.1.1_aarch64.deb", "7fc9cc8ce4e8212cabb70d782dbfdebffab1a42a5f9aee15b706be19e51a5368"),
    "c-ares": ("c/c-ares/c-ares_1.34.9_aarch64.deb", "623d84855e176f3f2a415d24c0e1d2f529356f4b5439bb3313e6d7ff0da4585c"),
    "libicu": ("libi/libicu/libicu_79.1_aarch64.deb", "83c980a010e957738e3567127801d66a1b9bd7e404a4fda98788048ee57d606c"),
    "libsqlite": ("libs/libsqlite/libsqlite_3.55.0_aarch64.deb", "0c8374c392f60b43eb61437dae1b30d1a45807960a6b80f356a398b6b722ea3a"),
    "zlib": ("z/zlib/zlib_1.4_aarch64.deb", "e3027565ae50bcd8ba5113c988b589754ae192c9cc3e6afbe3e4ed7c06b2598e"),
}
# Provided by Android itself; never copied.
SYSTEM_LIBRARIES = {"libc.so", "libm.so", "libdl.so", "liblog.so", "libandroid.so", "libz.so"}


def fetch(cache, name):
    url, expected = PACKAGES[name]
    archive = cache / f"phone-{name}.deb"
    if not archive.is_file():
        partial = archive.with_suffix(".part")
        subprocess.run(["curl", "-fsSL", "--retry", "2", "--max-time", "300", REPO + url, "-o", partial], check=True)
        partial.replace(archive)
    with archive.open("rb") as stream:
        if file_digest(stream, "sha256").hexdigest() != expected:
            raise ValueError(f"Package checksum mismatch: {archive}")
    return archive


def extract(archive, destination):
    with TemporaryDirectory() as work:
        if shutil.which("dpkg-deb"):
            subprocess.run(["dpkg-deb", "-x", archive, destination], check=True)
            return
        subprocess.run(["bsdtar", "-xf", archive, "-C", work], check=True)
        data = next(Path(work).glob("data.tar*"))
        subprocess.run(["bsdtar", "-xf", data, "-C", destination], check=True)


def needed(path):
    output = subprocess.run(["readelf", "-d", path], check=True, capture_output=True, text=True).stdout
    return [line.split("[", 1)[1].split("]", 1)[0] for line in output.splitlines() if "(NEEDED)" in line]


def add_bytes(tar, name, data, mode):
    info = tarfile.TarInfo(name)
    info.size = len(data)
    info.mode = mode
    info.mtime = 0
    tar.addfile(info, BytesIO(data))


def build_node(cache, assets):
    with TemporaryDirectory() as work:
        root = Path(work)
        for name in PACKAGES:
            extract(fetch(cache, name), root)
        usr = root / PREFIX
        node = usr / "bin/node"
        # Follow NEEDED from node through the libraries it pulls in; each one is stored under the exact name asked
        # for (symlinks resolved), so the dynamic linker finds it in lib/ without any renaming.
        libraries = {}
        queue = needed(node)
        while queue:
            soname = queue.pop()
            if soname in libraries or soname in SYSTEM_LIBRARIES:
                continue
            candidate = usr / "lib" / soname
            if not candidate.exists():
                raise FileNotFoundError(f"{soname} is needed by node but is not in the pinned packages")
            libraries[soname] = candidate.resolve()
            queue.extend(needed(libraries[soname]))
        target = assets / "phone-node.tar.gz"
        with tarfile.open(target, "w:gz", compresslevel=6) as tar:
            add_bytes(tar, "bin/node", node.read_bytes(), 0o700)
            for soname in sorted(libraries):
                add_bytes(tar, f"lib/{soname}", libraries[soname].read_bytes(), 0o600)
            for notice in ("LICENSE",):
                path = usr / "share/doc/nodejs-lts" / notice
                if path.is_file():
                    add_bytes(tar, f"share/nodejs-{notice}", path.read_bytes(), 0o600)
        print(f"phone-node.tar.gz: node {NODE_VERSION}, libraries: {', '.join(sorted(libraries))}")
        return target


def sha256(path):
    with path.open("rb") as stream:
        return file_digest(stream, "sha256").hexdigest()


if __name__ == "__main__":
    cache, assets = [Path(arg).resolve() for arg in sys.argv[1:3]]
    cache.mkdir(parents=True, exist_ok=True)
    assets.mkdir(parents=True, exist_ok=True)
    manifest = {"node": {"version": NODE_VERSION, "sha256": sha256(build_node(cache, assets))}}
    bundle = os.environ.get("FIRST_AGENT_PHONE_BUNDLE", "").strip()
    if bundle:
        source = Path(bundle).resolve()
        shutil.copyfile(source, assets / "first-agent-phone.tar.gz")
        with tarfile.open(source) as tar:
            member = tar.extractfile("first-agent-phone/VERSION")
            version = member.read().decode().strip() if member else "unknown"
        manifest["firstAgent"] = {"version": version, "sha256": sha256(source)}
        print(f"first-agent-phone.tar.gz: {version}")
    else:
        print("FIRST_AGENT_PHONE_BUNDLE is not set: the APK will not contain the first-agent server.")
    (assets / "phone-host.json").write_text(json.dumps(manifest, indent=2) + "\n")
