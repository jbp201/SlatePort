# SPDX-License-Identifier: GPL-3.0-or-later
import sys
from pathlib import Path
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import macos_target
import native_runtime


def exact_sub(source, before, after):
    count = source.count(before)
    if count != 1:
        raise AssertionError(f"expected one overlay anchor, found {count}: {before[:60]!r}")
    return source.replace(before, after, 1)


class MacOSOverlayTest(unittest.TestCase):
    def test_display_preferences_keep_migration_and_adaptive_cap(self):
        source = '''\
        static MacResolutionCap current(Context c) {
            String saved = c.getSharedPreferences("panel", Context.MODE_PRIVATE).getString(PREF, AUTO.name());
            try { return valueOf(saved); }
            catch (IllegalArgumentException e) { return AUTO; }
        }

        void save(Context c) {
            c.getSharedPreferences("panel", Context.MODE_PRIVATE).edit().putString(PREF, name()).apply();
        }
        static int[] geometry(Context c) {
            return MacDesktop.resolvePanelGeometry(prefs, false, MacResolutionCap.current(c).maxWidth,
                    1920, 1080, 420);
        }
'''
        transformed = macos_target.device(source, exact_sub, beta=False)
        self.assertIn('getString(PREF, null)', transformed)
        self.assertIn('MacDisplayProfile.migrateCap', transformed)
        self.assertIn('"mac_display_profile_migrated"', transformed)
        self.assertIn('effectiveMaxWidth(Context c)', transformed)
        self.assertIn('MacResolutionCap.current(c).effectiveMaxWidth(c)', transformed)

    def test_settings_keep_inline_adaptive_resolution_choice(self):
        source = '''\
            int[] geom = MacDesktop.resolveLocalGeometry(cap.maxWidth, dm[0], dm[1], dm[2]);
            String detail = desktopOverride
                    ? getString(R.string.settings_mac_resolution_desktop_override)
                    : cap == Device.MacResolutionCap.AUTO
                            ? getString(R.string.settings_mac_resolution_auto_detail, dims) : dims;
            String[] labels = new String[choiceCaps.length];
            labels[i] = choiceCaps[i] == 0
                    ? getString(R.string.settings_mac_resolution_auto_detail, dims) : dims;
'''
        transformed = macos_target.settings(source, exact_sub)
        self.assertIn('cap.effectiveMaxWidth(this)', transformed)
        self.assertIn('"自适应 · " + dims', transformed)
        self.assertIn('AUTO.effectiveMaxWidth(this)', transformed)
        self.assertIn('adaptive[0] + "×" + adaptive[1]', transformed)

    def test_publish_never_removes_existing_mac_root(self):
        source = '''\
            if (root.exists() && !deleteTree(root)) throw new IOException("cannot remove the old " + root);
            if (!staging.renameTo(root)) throw new IOException("cannot rename " + staging);
'''
        transformed = macos_target.install(source, exact_sub)
        self.assertIn('Files.move(staging.toPath(), root.toPath())', transformed)
        self.assertNotIn('deleteTree(root)', transformed)

    def test_native_patch_list_keeps_apfs_and_26b131_version_regression(self):
        self.assertEqual([path.name for path in native_runtime.PATCHES],
                         ["mac-apfs.patch", "mac-version.patch"])
        patch = native_runtime.PATCHES[-1].read_text("utf-8")
        self.assertIn('"27.2.1", "26B131"', patch)
        self.assertIn('checkMacOSData(t, "27.2.1", "26B131", 453116160, 54595680)', patch)


if __name__ == "__main__":
    unittest.main()
