# SPDX-License-Identifier: GPL-3.0-or-later
import io
import os
from pathlib import Path
import plistlib
import sys
import tempfile
import unittest
from contextlib import redirect_stdout

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import macos_profile


def put_plist(path, values):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(plistlib.dumps(values))


def make_root(path, build="26C91", *, identity=True, cache=True, launchd=False):
    version = macos_profile.PROFILES[build][0]
    put_plist(path / "System/Library/CoreServices/SystemVersion.plist", {
        "ProductName": "macOS", "ProductVersion": version, "ProductBuildVersion": build,
    })
    if identity:
        identity_path = path / "System/Library/Caches/idroid/identity"
        identity_path.parent.mkdir(parents=True, exist_ok=True)
        with identity_path.open("w", encoding="utf-8", newline="\n") as identity_file:
            identity_file.write(
                f"machine={macos_profile.MODEL}\nos_version={version}\nos_build={build}\n")
    if cache:
        cache_path = (path / "System/Volumes/Preboot/Cryptexes/OS/System/Library/dyld"
                      / "dyld_shared_cache_arm64e")
        cache_path.parent.mkdir(parents=True, exist_ok=True)
        header = bytearray(0x68)
        header[:15] = b"dyld_v1  arm64e"
        header[0x58:0x68] = bytes.fromhex("b24f50e5a1503af684dfd76c8ae3be44")
        cache_path.write_bytes(header)
    if launchd:
        entry = path / "sbin/launchd"
        entry.parent.mkdir(parents=True, exist_ok=True)
        entry.write_bytes(b"synthetic fixture marker")


class MacProfileDiagnosticsTest(unittest.TestCase):
    def checks(self, path, build=None):
        return {name: (state, detail) for name, state, detail
                in macos_profile.inspect_root(path, build)}

    def test_incomplete_26c91_staging_aggregates_independent_evidence(self):
        with tempfile.TemporaryDirectory() as temp:
            stage = Path(temp) / "root.new"
            make_root(stage, identity=False, launchd=False)
            version = stage / "System/Library/CoreServices/SystemVersion.plist"
            cache = (stage / "System/Volumes/Preboot/Cryptexes/OS/System/Library/dyld"
                     / "dyld_shared_cache_arm64e")
            before = (version.read_bytes(), cache.read_bytes())
            checks = self.checks(stage, "26C91")
            self.assertEqual(checks["system version"][0], "PASS")
            self.assertEqual(checks["guest identity file"][0], "FAIL")
            self.assertIn("b24f50e5a1503af684dfd76c8ae3be44", checks["shared cache"][1])
            self.assertEqual(checks["guest entry point"][0], "INCOMPLETE")
            self.assertEqual(checks["Darwin interfaces"][0], "NOT CHECKED")
            self.assertEqual((version.read_bytes(), cache.read_bytes()), before)

    def test_complete_synthetic_26b131_metadata_is_reported_without_claiming_boot(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp) / "root"
            make_root(root, "26B131", launchd=True)
            out = io.StringIO()
            with redirect_stdout(out):
                result = macos_profile.print_root_diagnosis(root, "26B131")
            self.assertEqual(result, 0)
            self.assertIn("Darwin interface values and runtime compatibility remain unverified", out.getvalue())

    def test_build_mismatch_and_bad_cache_header_are_distinguished(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp) / "root.new"
            make_root(root, "26C91")
            with (root / "System/Volumes/Preboot/Cryptexes/OS/System/Library/dyld"
                  / "dyld_shared_cache_arm64e").open("wb") as cache:
                cache.write(b"not a cache")
            checks = self.checks(root, "26B131")
            self.assertEqual(checks["system version"][0], "FAIL")
            self.assertIn("expected 26B131", checks["system version"][1])
            self.assertEqual(checks["guest identity file"][0], "PASS")
            self.assertIn("unexpected magic", checks["shared cache"][1])

    def test_missing_root_and_malformed_plist_are_safe_failures(self):
        with tempfile.TemporaryDirectory() as temp:
            missing = self.checks(Path(temp) / "missing")
            self.assertEqual(missing["root"][0], "FAIL")
            root = Path(temp) / "root.new"
            root.mkdir()
            version = root / "System/Library/CoreServices/SystemVersion.plist"
            version.parent.mkdir(parents=True)
            version.write_bytes(b"not a plist")
            checks = self.checks(root)
            self.assertEqual(checks["system version"][0], "FAIL")
            put_plist(version, {
                "ProductName": "macOS", "ProductVersion": "27.3.1", "ProductBuildVersion": [],
            })
            checks = self.checks(root)
            self.assertEqual(checks["system version"][0], "FAIL")
            self.assertEqual(checks["guest identity file"][0], "FAIL")

    def test_symlinked_system_tree_is_not_read(self):
        with tempfile.TemporaryDirectory() as temp:
            base = Path(temp)
            root = base / "root.new"
            root.mkdir()
            outside = base / "outside/System"
            put_plist(outside / "Library/CoreServices/SystemVersion.plist", {
                "ProductName": "macOS", "ProductVersion": "27.3.1", "ProductBuildVersion": "26C91",
            })
            try:
                os.symlink(outside, root / "System", target_is_directory=True)
            except OSError as error:
                self.skipTest(f"directory symlink unavailable: {error}")
            self.assertEqual(self.checks(root)["system version"][0], "FAIL")


if __name__ == "__main__":
    unittest.main()
