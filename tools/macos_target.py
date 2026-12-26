# SPDX-License-Identifier: GPL-3.0-or-later
"""Apply the stable Mac display and install-safety overlays."""


def device(s, sub, beta):
    if not beta:
        s = sub(s, """\
        static MacResolutionCap current(Context c) {
            String saved = c.getSharedPreferences("panel", Context.MODE_PRIVATE).getString(PREF, AUTO.name());
            try { return valueOf(saved); }
            catch (IllegalArgumentException e) { return AUTO; }
        }

        void save(Context c) {
            c.getSharedPreferences("panel", Context.MODE_PRIVATE).edit().putString(PREF, name()).apply();
        }""", """\
        static MacResolutionCap current(Context c) {
            android.content.SharedPreferences panel = c.getSharedPreferences("panel", Context.MODE_PRIVATE);
            String saved = panel.getString(PREF, null);
            if (!panel.getBoolean("mac_display_profile_migrated", false)) {
                android.content.SharedPreferences slate = c.getSharedPreferences("slate", Context.MODE_PRIVATE);
                saved = MacDisplayProfile.migrateCap(slate.contains("resolution"),
                        slate.getInt("resolution", 0), slate.contains("mode"), slate.getInt("mode", 0), saved);
                panel.edit().putString(PREF, saved).putBoolean("mac_display_profile_migrated", true).apply();
            }
            if (!MacDisplayProfile.validCap(saved)) saved = AUTO.name();
            try { return valueOf(saved); }
            catch (IllegalArgumentException e) { return AUTO; }
        }

        void save(Context c) {
            c.getSharedPreferences("panel", Context.MODE_PRIVATE).edit()
                    .putString(PREF, name())
                    .putBoolean("mac_display_profile_migrated", true).apply();
        }""")

    s = sub(s, "        void save(Context c) {", """\
        int effectiveMaxWidth(Context c) {
            if (this != AUTO) return maxWidth;
            android.os.PowerManager power = c.getSystemService(android.os.PowerManager.class);
            android.os.BatteryManager battery = c.getSystemService(android.os.BatteryManager.class);
            int thermal = android.os.Build.VERSION.SDK_INT >= 29 && power != null
                    ? power.getCurrentThermalStatus() : 0;
            boolean saver = power != null && power.isPowerSaveMode();
            int level = battery != null
                    ? battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) : -1;
            boolean charging = battery != null && battery.isCharging();
            return Plan.resolution(1920, thermal, saver, level, charging);
        }

        void save(Context c) {""")
    return sub(s, "MacResolutionCap.current(c).maxWidth,",
               "MacResolutionCap.current(c).effectiveMaxWidth(c),")


def settings(s, sub):
    s = sub(s, "MacDesktop.resolveLocalGeometry(cap.maxWidth, dm[0], dm[1], dm[2])",
            "MacDesktop.resolveLocalGeometry(cap.effectiveMaxWidth(this), dm[0], dm[1], dm[2])")
    s = sub(s,
            """\
            String detail = desktopOverride
                    ? getString(R.string.settings_mac_resolution_desktop_override)
                    : cap == Device.MacResolutionCap.AUTO
                            ? getString(R.string.settings_mac_resolution_auto_detail, dims) : dims;""",
            """\
            String detail = desktopOverride
                    ? getString(R.string.settings_mac_resolution_desktop_override)
                    : cap == Device.MacResolutionCap.AUTO ? "自适应 · " + dims : dims;""")
    s = sub(s, "        String[] labels = new String[choiceCaps.length];",
            "        String[] labels = new String[choiceCaps.length];\n"
            "        int[] adaptive = MacDesktop.resolveLocalGeometry("
            "Device.MacResolutionCap.AUTO.effectiveMaxWidth(this), dm[0], dm[1], dm[2]);")
    return sub(s,
               """\
            labels[i] = choiceCaps[i] == 0
                    ? getString(R.string.settings_mac_resolution_auto_detail, dims) : dims;""",
               """\
            labels[i] = choiceCaps[i] == 0
                    ? "自适应 · " + adaptive[0] + "×" + adaptive[1] : dims;""")


def install(s, sub):
    # Never delete an existing root during a retry. Files.move fails if the 26B131 root exists.
    return sub(s, """\
            if (root.exists() && !deleteTree(root)) throw new IOException("cannot remove the old " + root);
            if (!staging.renameTo(root)) throw new IOException("cannot rename " + staging);""",
               "            java.nio.file.Files.move(staging.toPath(), root.toPath());")


def inject(s, name, sub, *, beta):
    if name == "Device.java":
        return device(s, sub, beta)
    if beta:
        return s
    if name == "SettingsActivity.java":
        return settings(s, sub)
    if name == "FirmwareInstall.java":
        return install(s, sub)
    return s
