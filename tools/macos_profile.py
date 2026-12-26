# SPDX-License-Identifier: GPL-3.0-or-later
"""Read-only Mac version checks for a local Apple catalog or an extracted guest root."""
import argparse
from pathlib import Path
import plistlib
import stat
from urllib.parse import urlsplit

MODEL = "MacBookAir10,1"
# Product version, loginwindow system stamp and build stamp (tiann/iDroid#2990).
PROFILES = {
    "26B131": ("27.2.1", 453116160, 54595680),
    "26C91": ("27.3.1", 453181696, 54659936),
}


def check(label, actual, **expected):
    for key, value in expected.items():
        if actual.get(key) != value:
            raise ValueError(f"{label}: {key} expected {value!r}, got {actual.get(key)!r}")


def catalog_restore(path, build):
    catalog = plistlib.loads(path.read_bytes())
    devices = catalog["MobileDeviceSoftwareVersionsByVersion"]["1"]["MobileDeviceSoftwareVersions"]
    restore = devices[MODEL][build]["Restore"]
    version = PROFILES[build][0]
    check(MODEL, restore, ProductVersion=version, BuildVersion=build)
    url = urlsplit(restore["FirmwareURL"])
    if (url.scheme != "https" or url.netloc != "updates.cdn-apple.com"
            or not url.path.endswith(f"/UniversalMac_{version}_{build}_Restore.ipsw")):
        raise ValueError(f"{MODEL}: unexpected archive for {build}")
    return restore


def check_catalog(path, build):
    return catalog_restore(path, build)["FirmwareURL"]


def check_root(root, fresh=False, expected_build=None):
    library = root / "System/Library"
    system = plistlib.loads((library / "CoreServices/SystemVersion.plist").read_bytes())
    build = system["ProductBuildVersion"]
    if build not in PROFILES:
        raise ValueError(f"SystemVersion.plist: unsupported build {build!r}, expected one of {', '.join(PROFILES)}")
    if expected_build:
        check("SystemVersion.plist", system, ProductBuildVersion=expected_build)
    version, system_stamp, build_stamp = PROFILES[build]
    check("SystemVersion.plist", system, ProductName="macOS", ProductVersion=version)
    # Match identity.cpp's first read and stop at the first NUL. A defaulted sysctl
    # value is not evidence that the installed root has a current identity.
    path = library / "Caches/idroid/identity"
    try:
        with path.open("rb") as f:
            lines = f.read(2047).split(b"\0", 1)[0].decode("utf-8").split("\n")
    except FileNotFoundError:
        raise ValueError(f"missing {path}, check retained DeviceTree and fwprep-registry.log") from None
    fields = {}
    for line in lines:
        key, _, value = line.partition("=")
        if value:
            fields[key] = value
    check("identity (check fwprep-registry.log)", fields, machine=MODEL, os_version=version, os_build=build)
    if fresh:
        prefs = root / "Users/darwin/Library/Preferences"
        for name in ("loginwindow.plist", "com.apple.loginwindow.plist"):
            check(name, plistlib.loads((prefs / name).read_bytes()),
                  SystemVersionStampAsString=version, BuildVersionStampAsString=build,
                  SystemVersionStampAsNumber=system_stamp, BuildVersionStampAsNumber=build_stamp,
                  MiniBuddyLaunchedForBuild=build)
        name = "com.apple.SetupAssistant.plist"
        check(name, plistlib.loads((prefs / name).read_bytes()),
              LastSeenBuddyBuildVersion=build, LastSeenCloudProductVersion=version)
        menu = root / "Library/Preferences/FeatureFlags/Domain/MenuBar.plist"
        check("MenuBarQFA", plistlib.loads(menu.read_bytes())["MenuBarQFA"], Enabled=True)
    return f"{MODEL} macOS {version} ({build})"


def inspect_root(root, expected_build=None):
    """Report independent version and preparation evidence without changing a guest root.

    The shared-cache header is read only through its public magic and UUID fields. A UUID
    identifies the staged cache and says nothing by itself about whether it is supported.
    """
    root = Path(root)
    result = []

    def regular_file(path):
        """Reject a symlink at any component below the selected root."""
        try:
            relative = path.relative_to(root)
            current = root
            parts = relative.parts
            for index, part in enumerate(parts):
                current = current / part
                info = current.lstat()
                if stat.S_ISLNK(info.st_mode):
                    return False
                if index + 1 < len(parts) and not stat.S_ISDIR(info.st_mode):
                    return False
                if index + 1 == len(parts) and not stat.S_ISREG(info.st_mode):
                    return False
            return True
        except (OSError, ValueError):
            return False

    def record(name, state, detail):
        result.append((name, state, detail))

    if root.is_symlink() or not root.is_dir():
        record("root", "FAIL", "path is missing, not a directory, or is a symlink")
        return result
    record("root", "PASS", "read-only directory inspection")

    library = root / "System/Library"
    system_path = library / "CoreServices/SystemVersion.plist"
    system = None
    build = None
    try:
        if not regular_file(system_path):
            raise FileNotFoundError(system_path)
        if system_path.stat().st_size > 1 << 20:
            raise ValueError("SystemVersion.plist exceeds 1 MiB")
        system = plistlib.loads(system_path.read_bytes())
        if not isinstance(system, dict):
            raise ValueError("SystemVersion.plist is not a dictionary")
        build = system.get("ProductBuildVersion")
        if not isinstance(build, str) or build not in PROFILES:
            raise ValueError(f"unsupported build {build!r}")
        version = PROFILES[build][0]
        check("SystemVersion.plist", system, ProductName="macOS", ProductVersion=version,
              ProductBuildVersion=build)
        if expected_build and build != expected_build:
            raise ValueError(f"expected {expected_build}, got {build}")
        record("system version", "PASS", f"macOS {version} ({build})")
    except (FileNotFoundError, OSError, ValueError, KeyError, plistlib.InvalidFileException) as error:
        record("system version", "FAIL", str(error))

    identity_path = library / "Caches/idroid/identity"
    try:
        if not regular_file(identity_path):
            raise FileNotFoundError(identity_path)
        with identity_path.open("rb") as identity:
            lines = identity.read(2047).split(b"\0", 1)[0].decode("utf-8").split("\n")
        fields = {}
        for line in lines:
            key, _, value = line.partition("=")
            if value:
                fields[key] = value
        if not isinstance(build, str) or build not in PROFILES:
            raise ValueError("cannot validate identity without a supported SystemVersion.plist")
        version = PROFILES[build][0]
        check("identity", fields, machine=MODEL, os_version=version, os_build=build)
        record("guest identity file", "PASS", f"{MODEL} {version} ({build})")
    except (FileNotFoundError, OSError, UnicodeError, ValueError) as error:
        record("guest identity file", "FAIL", str(error))

    cache_path = (root / "System/Volumes/Preboot/Cryptexes/OS/System/Library/dyld"
                  / "dyld_shared_cache_arm64e")
    try:
        if not regular_file(cache_path):
            raise FileNotFoundError(cache_path)
        with cache_path.open("rb") as cache:
            header = cache.read(0x68)
        if len(header) != 0x68 or not header.startswith(b"dyld_v1"):
            raise ValueError("shared-cache header is absent or has an unexpected magic")
        cache_uuid = header[0x58:0x68].hex()
        record("shared cache", "PASS", f"header readable; UUID {cache_uuid} (identifier only)")
    except (FileNotFoundError, OSError, ValueError) as error:
        record("shared cache", "FAIL", str(error))

    launchd = root / "sbin/launchd"
    if not regular_file(launchd):
        record("guest entry point", "INCOMPLETE", "sbin/launchd is absent; root is not publishable")
    else:
        record("guest entry point", "PASS", "sbin/launchd is present")
    record("Darwin interfaces", "NOT CHECKED",
           "offline root inspection cannot establish kern.osversion, kern.osproductversion, or kern.version")
    return result


def print_root_diagnosis(root, expected_build=None):
    checks = inspect_root(root, expected_build)
    for name, state, detail in checks:
        print(f"{name}: {state} | {detail}")
    ready = bool(checks) and all(state == "PASS" for name, state, _ in checks
                                 if name != "Darwin interfaces")
    if ready:
        print("result: root metadata and guest entry point are present; Darwin interface values and runtime compatibility remain unverified")
        return 0
    print("result: staged or incomplete root; inspect the listed evidence before another install attempt")
    return 1


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_subparsers(dest="mode", required=True)
    catalog = modes.add_parser("catalog", help="check a release in a local Apple catalog")
    catalog.add_argument("path", type=Path)
    catalog.add_argument("--build", choices=PROFILES, default="26C91")
    root = modes.add_parser("root", help="compare SystemVersion.plist with ikernel's version source")
    root.add_argument("path", type=Path)
    root.add_argument("--build", choices=PROFILES, help="require a particular installed build")
    root.add_argument("--fresh", action="store_true", help="also check fwprep preferences before first login")
    diagnose = modes.add_parser("diagnose", help="report read-only version and staging evidence")
    diagnose.add_argument("path", type=Path)
    diagnose.add_argument("--build", choices=PROFILES, help="require a particular build")
    args = parser.parse_args()
    try:
        if args.mode == "catalog":
            print(check_catalog(args.path, args.build))
        elif args.mode == "root":
            print(check_root(args.path, args.fresh, args.build))
        else:
            raise SystemExit(print_root_diagnosis(args.path, args.build))
    except (KeyError, OSError, ValueError, plistlib.InvalidFileException) as error:
        parser.exit(1, f"{args.path}: {error}\n")
