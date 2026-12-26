# SPDX-License-Identifier: GPL-3.0-or-later
"""Read-only Mac version checks for a local Apple catalog or an extracted guest root."""
import argparse
from pathlib import Path
import plistlib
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
    args = parser.parse_args()
    try:
        print(check_catalog(args.path, args.build) if args.mode == "catalog"
              else check_root(args.path, args.fresh, args.build))
    except (KeyError, OSError, ValueError, plistlib.InvalidFileException) as error:
        parser.exit(1, f"{args.path}: {error}\n")
