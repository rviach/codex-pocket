#!/usr/bin/env python3
"""Prepare Android/AArch64 binaries from pinned Termux packages."""
from concurrent.futures import ThreadPoolExecutor
from hashlib import file_digest
from pathlib import Path
from shutil import copyfile, copyfileobj, which
import subprocess
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile

REPO = "https://packages.termux.dev/apt/termux-main/pool/main/"
PREFIX = Path("data/data/com.termux/files/usr")
PACKAGES = {
    "openssl": ("o/openssl3/openssl3_3.6.5_aarch64.deb", "8efc6eb4dc623d669ede8da9c05a52e263ea676d394cc6560cfade0d55ffdcf4"),
    "ca-certificates": ("c/ca-certificates/ca-certificates_1:2026.12.03_all.deb", "88f0589eed0543064cf74b3c327e5dfe17a83dd00081e285c778872fddce7540"),
    "pcre2": ("p/pcre2/pcre2_10.50_aarch64.deb", "969ac071b689f7b18aff3443270be8ad87d10c55378de7d0acae86399fb292ee"),
    "ripgrep": ("r/ripgrep/ripgrep_16.0.0_aarch64.deb", "b24d44fd66baf62aeee78c12fabe9dcac6424add0daa271645312d4276be9f59"),
    "bash": ("b/bash/bash_5.3.20_aarch64.deb", "26b5b3ab5b0ac0e3b372ac1e7ddd89270519c1eb25b88fe4175485c2de8086b2"),
    "libandroid-support": ("liba/libandroid-support/libandroid-support_29-1_aarch64.deb", "f2f145d6135ad4843ac9670153be3e3944dc1e6f1736d46d2306c28f2b86f517"),
    "libiconv": ("libi/libiconv/libiconv_1.19.1_aarch64.deb", "a1c6323eff4f660e16ae6f5832356444b3269c19a4f61146355a49e7c4be5ed1"),
    "ncurses": ("n/ncurses/ncurses_6.6.20260307+really6.5.20250830_aarch64.deb", "f44bbfdc3d42ec0217bffa978309390e59cea5a48a9a83226d4a496c42ad0b99"),
    "readline": ("r/readline/readline_8.3.6_aarch64.deb", "616cc73009bc0223f61caed8dd09455714455aa5ea5e180126e2f69c4c775136"),
    "proot": ("p/proot/proot_5.1.107.105_aarch64.deb", "da329490a50b9708d3be17357013cb3cd1c20b84c1849b51d437cb19ea2b1439"),
    "libandroid-shmem": ("liba/libandroid-shmem/libandroid-shmem_0.7_aarch64.deb", "0da3a24d558b93c92bcf8d611e0826a99ff96e396b148e6cdf33b47c47c57ff6"),
    "libtalloc": ("libt/libtalloc/libtalloc_2.5.0_aarch64.deb", "556591f43bb773ad8777e1a29522640866a55f95dab71914418b94a8c58ad5a7"),
}
EXECUTABLES = {
    "bash": ("bin/bash", "libpocketbash.so"),
    "ripgrep": ("bin/rg", "libpocketrg.so"),
}
# Android extracts APK native entries named lib*.so. Keep replacement names the
# same length so ELF string offsets and symbol version references stay valid.
LIBRARY_NAMES = {
    "libssl.so.3": "libossl3.so",
    "libcrypto.so.3": "libcrypto3x.so",
    "libreadline.so.8": "libreadline8x.so",
    "libncursesw.so.6": "libncursesw6x.so",
}
PTY_APK = "termux-terminal-v0.118.3.apk"
PTY_URL = ("https://github.com/termux/termux-app/releases/download/v0.118.3/"
           "termux-app_v0.118.3%2Bgithub-debug_arm64-v8a.apk")
PTY_SHA256 = "72fdb596045116bf5ba1b5bdf5b26fddb9acc0bd074ad9f2da9eb0ae85e83a4e"


def fetch(cache, name):
    url, expected = PACKAGES[name]
    archive = cache / (name + ".deb")
    if not archive.is_file():
        partial = archive.with_suffix(".part")
        subprocess.run(["curl", "-fsSL", "--retry", "2", "--max-time", "120",
                        REPO + url, "-o", partial], check=True)
        partial.replace(archive)
    with archive.open("rb") as stream:
        if file_digest(stream, "sha256").hexdigest() != expected:
            raise ValueError(f"Package checksum mismatch: {archive}")
    extract_deb(archive, cache / name)


def extract_deb(archive, destination):
    """Unpack a .deb's data archive; bsdtar is the fallback where dpkg-deb is not installed."""
    if which("dpkg-deb"):
        subprocess.run(["dpkg-deb", "-x", archive, destination], check=True)
        return
    destination.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory() as work:
        subprocess.run(["bsdtar", "-xf", archive, "-C", work], check=True)
        data = next(Path(work).glob("data.tar*"))
        subprocess.run(["bsdtar", "-xf", data, "-C", destination], check=True)


def package(cache, lib, assets):
    def stage(pkg, path, name=None):
        source = cache / pkg / PREFIX / path
        destination = lib / (name or source.name)
        data = source.read_bytes()
        for old, new in LIBRARY_NAMES.items():
            assert len(old) == len(new)
            data = data.replace(old.encode() + b"\0", new.encode() + b"\0")
        if name == "libpocketproot.so":
            old = b"libtalloc.so.2\0"
            new = b"libtalloc.so\0\0\0"
            assert len(old) == len(new) and data.count(old) == 1
            data = data.replace(old, new)
        destination.write_bytes(data)

    for pkg, (path, name) in EXECUTABLES.items():
        stage(pkg, path, name)
    stage("openssl", "lib/libssl.so.3", LIBRARY_NAMES["libssl.so.3"])
    stage("openssl", "lib/libcrypto.so.3", LIBRARY_NAMES["libcrypto.so.3"])
    stage("readline", "lib/libreadline.so.8.3", LIBRARY_NAMES["libreadline.so.8"])
    stage("ncurses", "lib/libncursesw.so.6.5", LIBRARY_NAMES["libncursesw.so.6"])
    stage("pcre2", "lib/libpcre2-8.so")
    stage("libandroid-support", "lib/libandroid-support.so")
    stage("libiconv", "lib/libiconv.so")
    stage("proot", "bin/proot", "libpocketproot.so")
    stage("proot", "libexec/proot/loader", "libpocketprootloader.so")
    stage("libandroid-shmem", "lib/libandroid-shmem.so")
    stage("libtalloc", "lib/libtalloc.so.2.5.0", "libtalloc.so")
    cert = cache / "ca-certificates" / PREFIX / "etc/tls/cert.pem"
    copyfile(cert, assets / "cert.pem")
    licenses = Path(__file__).resolve().parent.parent / "third_party/proot"
    for name in ("LICENSE-GPL-2.0.txt", "LICENSE-GPL-3.0.txt", "LICENSE-BSD-3-Clause.txt"):
        copyfile(licenses / name, assets / ("proot-" + name))
    for notice in ("LICENSE", "NOTICE"):
        copyfile(Path(__file__).resolve().parent.parent / "app/src/main/assets" / f"codex-{notice}",
                 assets / f"codex-{notice}")
    copyfile(cache / "ncurses" / PREFIX / "share/terminfo/x/xterm-256color", assets / "xterm-256color")


def package_pty(cache, lib):
    archive = cache / PTY_APK
    if not archive.is_file():
        partial = archive.with_suffix(".part")
        subprocess.run(["curl", "-fsSL", "--retry", "2", "--max-time", "120",
                        PTY_URL, "-o", partial], check=True)
        partial.replace(archive)
    with archive.open("rb") as stream:
        if file_digest(stream, "sha256").hexdigest() != PTY_SHA256:
            raise ValueError(f"PTY package checksum mismatch: {archive}")
    with ZipFile(archive) as apk, (lib / "libtermux.so").open("wb") as target:
        with apk.open("lib/arm64-v8a/libtermux.so") as source:
            copyfileobj(source, target)


if __name__ == "__main__":
    cache, lib, assets = [Path(arg).resolve() for arg in sys.argv[1:]]
    for directory in (cache, lib, assets):
        directory.mkdir(parents=True, exist_ok=True)
    with ThreadPoolExecutor(max_workers=4) as pool:
        list(pool.map(lambda name: fetch(cache, name), PACKAGES))
    package(cache, lib, assets)
    package_pty(cache, lib)
