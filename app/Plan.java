// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

/** Pure policy. Keep real space, the user's budget and a host safety margin distinct. */
final class Plan {
    static final long GIB = 1L << 30;
    static final long RESERVE = 8 * GIB;
    static final int MIN = 64, MAX = 384;
    static long remaining(long free, long used, int gib) {
        if (used < 0 || gib < MIN || gib > MAX || free <= RESERVE) return 0;
        return Math.min(free - RESERVE, Math.max(0L, gib * GIB - used));
    }
    static long required(long peak, long download, long have) {
        return Math.max(0L, peak - Math.min(Math.max(0L,have), Math.max(0L,download)));
    }
    static boolean auto(boolean armed, boolean unmetered, boolean ready, boolean busy,
                        long remaining, long required) {
        return armed && unmetered && !ready && !busy && remaining >= required && required > 0;
    }
    static int resolution(int target, int thermal, boolean saver, int battery, boolean charging) {
        if (thermal >= 3 || (!charging && battery >= 0 && battery < 15)) return 1280;
        if (saver || thermal >= 2) return Math.min(target, 1600);
        return target;
    }
    static int version(String value) {
        if (value == null || !value.matches("[0-9]{1,3}(\\.[0-9]{1,3}){0,2}")) return -1;
        String[] p = value.split("\\.");
        int result = 0;
        for (int i=0; i<3; i++) result = result*1000 + (i<p.length ? Integer.parseInt(p[i]) : 0);
        return result;
    }
}
