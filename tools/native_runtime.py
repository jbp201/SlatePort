# SPDX-License-Identifier: GPL-3.0-or-later
"""Build the paired macOS kernel and firmware preparer without rebuilding GPU assets."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / ".cache/slate-native"
REV = "ef1b39e5a4d042cd524f1823180c2587aef50417"
SOURCE = ("https://codeload.github.com/enoootina/iDroid/zip/" + REV,
          "9d0a17e5b0625e0b15a15c09cff9fa81b60879fbc912c69720cbd493ee0951a2")
PATCHES = (ROOT / "tools/patches/mac-apfs.patch", ROOT / "tools/patches/mac-version.patch",
           ROOT / "tools/patches/mac-26C91-install.patch")
GO = BASE / "go/bin/go.exe" if os.name == "nt" and (BASE / "go/bin/go.exe").is_file() else "go"
NDK = "29.0.14206865"
LIBS = ("libikernel.so", "libfwprep.so")
GO_APFS = "github.com/blacktop/go-apfs"


def ndk_path():
    sdk = os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"]
    candidates = [Path(os.environ.get("ANDROID_NDK", ".")), BASE / "android-ndk-r29",
                  Path(sdk) / "ndk" / NDK]
    for ndk in candidates:
        stamp = ndk / "source.properties"
        if stamp.is_file() and ("Pkg.Revision = " + NDK) in stamp.read_text():
            return ndk.resolve()
    raise SystemExit(f"Install Android NDK {NDK} or set ANDROID_NDK to its location.")


def go_env():
    env = dict(os.environ)
    if GO != "go":
        env.update(GOPATH=str(BASE / "gopath"), GOCACHE=str(BASE / "gocache"))
    return env


def prepare(archive, work, env):
    # The archive is SHA-256 verified before calling this function. Extract only the two targets.
    src = work / "src"
    with ZipFile(archive) as z:
        for member in z.namelist():
            name = member.removeprefix("iDroid-" + REV + "/")
            if name.endswith("/") or not name.startswith(("CMakeLists.txt", "kernel/", "tools/fwprep/",
                                                         "guest/installer/adhoc_sign.h")):
                continue
            out = src / name
            out.parent.mkdir(exist_ok=True, parents=True)
            out.write_bytes(z.read(member))

    def apply(folder, patch):
        # Do not let git treat an ignored build directory as a pathspec in the parent checkout.
        subprocess.run(["git", "apply", "--unidiff-zero", patch], cwd=folder, check=True,
                       env=dict(env, GIT_CEILING_DIRECTORIES=str(folder.parent)))

    for patch in PATCHES:
        apply(src, patch)
    fw = src / "tools/fwprep"
    # Check the module cache against Orbit's go.sum before copying and patching go-apfs.
    subprocess.run([GO, "mod", "download"], cwd=fw, check=True, env=env)
    subprocess.run([GO, "mod", "verify"], cwd=fw, check=True, env=env)
    apfs = subprocess.check_output([GO, "list", "-m", "-f", "{{.Dir}}", GO_APFS],
                                   cwd=fw, env=env, text=True).strip()
    copy = fw.parent / "apfs"
    shutil.copytree(apfs, copy, copy_function=shutil.copyfile)
    copy.chmod(0o755)
    for f in ("go-apfs.patch", "go-apfs-owner.patch", "go-apfs-meta.patch"):
        apply(copy, fw / f)
    subprocess.run([GO, "mod", "edit", "-replace=" + GO_APFS + "=../apfs"],
                   cwd=fw, env=env, check=True)
    return src


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def build(archive, *, test=False):
    BASE.mkdir(parents=True, exist_ok=True)
    env = go_env()
    goversion = subprocess.check_output([GO, "env", "GOVERSION"], text=True, env=env).strip()
    key = hashlib.sha256((SOURCE[1] + NDK + goversion + sys.platform + "".join(map(digest, PATCHES))
                          + digest(Path(__file__))).encode()).hexdigest()[:20]
    out = BASE / key
    stamp = out / "hashes.json"
    libs = {name: out / name for name in LIBS}
    if not test and stamp.is_file():
        saved = json.loads(stamp.read_text())
        if all(path.is_file() and digest(path) == saved.get(name) for name, path in libs.items()):
            return libs

    ndk = ndk_path()
    compiler = next((ndk / "toolchains/llvm/prebuilt").glob("*/bin"))
    with tempfile.TemporaryDirectory(dir=BASE) as directory:
        work = Path(directory)
        src = prepare(archive, work, env)
        fw = src / "tools/fwprep"
        if test:
            subprocess.run([GO, "test", "-run",
                            "^Test(MacAPFSPhysicalStores|PrepareMacOSDataUmaskAndLaunchAgents|"
                            "MacCachePatchProfileRequiresBuildAndUUID|UnsupportedMacCacheProfilePreservesBytes)$",
                            "."],
                           check=True, cwd=fw, env=env)
        binary = work / "android"
        # Strip at link time so the build ID never hashes debug paths from the temporary tree.
        subprocess.run(["cmake", "-S", src, "-B", binary, "-G", "Ninja",
                        "-DCMAKE_BUILD_TYPE=Release", "-DANDROID_ABI=arm64-v8a",
                        "-DANDROID_PLATFORM=android-33",
                        "-DCMAKE_TOOLCHAIN_FILE=" + (ndk / "build/cmake/android.toolchain.cmake").as_posix(),
                        "-DCMAKE_EXE_LINKER_FLAGS=-Wl,--strip-all",
                        "-DCMAKE_CXX_FLAGS=-ffile-prefix-map=" + src.as_posix() + "=."], check=True)
        subprocess.run(["cmake", "--build", binary, "--parallel", str(min(os.cpu_count() or 2, 6))],
                       check=True)
        suffix = ".exe" if os.name == "nt" else ""
        (binary / "ikernel").replace(work / LIBS[0])
        cc = compiler / ("clang" + suffix)
        cross = dict(env, GOOS="android", GOARCH="arm64", CGO_ENABLED="1",
                     CC=f'"{cc.as_posix()}" --target=aarch64-linux-android29')
        subprocess.run([GO, "build", "-trimpath", "-buildvcs=false", "-ldflags=-s -w",
                        "-o", work / LIBS[1], "."], env=cross, cwd=fw, check=True)
        out.mkdir(exist_ok=True)
        for name in LIBS:
            (work / name).replace(out / name)
        stamp.write_text(json.dumps({k: digest(p) for k, p in libs.items()}, indent=2))
        return libs
