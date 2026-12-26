// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

/** Shared keys and migration rules for the selected macOS display cap. */
final class MacDisplayProfile {
    static final String AUTO = "AUTO";
    private static final String CAP = "mac_local_max_width";
    private static final String MIGRATED = "mac_display_profile_migrated";
    private static final String CUSTOM = "mac_local_max_width.custom";

    interface Store {
        String getString(String key, String fallback);
        void putString(String key, String value);
        void putSelection(String key, String value, String migrationKey);
    }

    private MacDisplayProfile() {}

    static String key(String base, String build) {
        if (MacTargetBuild.DEFAULT.equals(build)) return base;
        if (MacTargetBuild.LATEST.equals(build)) return base + "." + build;
        throw new IllegalArgumentException("Unknown Mac build " + build);
    }

    static String capKey(String build) { return key(CAP, build); }
    static String migratedKey(String build) { return key(MIGRATED, build); }
    static String customKey(String build) { return key(CUSTOM, build); }
    static String legacyKey(String name, String build) { return key(name, build); }

    static boolean validCap(String name) {
        if (AUTO.equals(name)) return true;
        if (name == null || !name.startsWith("W")) return false;
        try { return Plan.indexOfWidth(Integer.parseInt(name.substring(1))) >= 0; }
        catch (NumberFormatException invalid) { return false; }
    }

    static String capForWidth(int width) {
        if (width == 0) return AUTO;
        return Plan.indexOfWidth(width) >= 0 ? "W" + width : null;
    }

    static int width(String name) {
        if (name == null || AUTO.equals(name)) return 0;
        if (!validCap(name)) return 0;
        return Integer.parseInt(name.substring(1));
    }

    /** Old SlatePort width/mode wins once when present, preserving AUTO's adaptive meaning. */
    static String migrateCap(boolean hasLegacyWidth, int legacyWidth,
                             boolean hasLegacyMode, int legacyMode, String previousCap) {
        if (hasLegacyWidth) {
            String migrated = capForWidth(legacyWidth);
            return migrated == null ? AUTO : migrated;
        }
        if (hasLegacyMode) {
            int width = legacyMode == 1 ? 1920 : legacyMode == 2 ? 1600 : legacyMode == 3 ? 1280 : 0;
            return capForWidth(width);
        }
        return validCap(previousCap) ? previousCap : AUTO;
    }

    static String selectedCap(Store store, String build) {
        if (store == null) return AUTO;
        String value=store.getString(capKey(build),null);
        return validCap(value)?value:AUTO;
    }

    static boolean saveSelection(Store store, String build, String cap, boolean confirmed) {
        if (!confirmed || store == null || !validCap(cap)) return false;
        store.putSelection(capKey(build),cap,migratedKey(build));
        return true;
    }

    static boolean saveCustom(Store store, String build, String cap, boolean confirmed) {
        if (!confirmed || store == null || !validCap(cap)) return false;
        store.putString(customKey(build), cap);
        return true;
    }

    static String customCap(Store store, String build) {
        if (store == null) return null;
        String value = store.getString(customKey(build), null);
        return validCap(value) ? value : null;
    }

    /** A canceled restore is deliberately a read-only operation. */
    static boolean restoreCustom(Store store, String build, boolean confirmed) {
        if (!confirmed) return false;
        String cap=customCap(store,build);
        return cap!=null && saveSelection(store,build,cap,true);
    }

    /** Build IDs kept here so this policy can run in the plain JVM test harness. */
    private static final class MacTargetBuild {
        static final String DEFAULT = "26B131";
        static final String LATEST = "26C91";
    }
}
