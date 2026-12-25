// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

/** Pure policy. Keep real space, the user's budget and a host safety margin distinct. */
final class Plan {
    static final long GIB = 1L << 30;
    static final long RESERVE = 8 * GIB;
    static final int MIN = 16, MAX = 1024, STEP = 4;
    /** Lenovo Y900 13 native panel: 3840 x 2560. */
    static final int NATIVE_WIDTH = 3840;
    /** Manual desktop widths, widest first. Height follows the device's 3:2 display aspect. */
    static final int[] WIDTHS = {3840, 3360, 3200, 2880, 2560, 2400, 1920, 1600, 1440, 1280};
    static int indexOfWidth(int width) {
        for (int i = 0; i < WIDTHS.length; i++) if (WIDTHS[i] == width) return i;
        return -1;
    }
    /**
     * Landscape {width, height} for a macOS panel width cap. Existing caps up to 2560 only
     * downscale, exactly as iDroid v0.12.0 did. Explicit higher choices scale to the requested
     * width up to 3840 so the Y900 13 can use its native 3840 x 2560 panel even when Android
     * runs its display at a reduced mode. Heights are rounded to an even pixel count.
     */
    static int[] localGeometry(int maxWidth, int displayW, int displayH) {
        int w = Math.max(displayW, displayH), h = Math.min(displayW, displayH);
        if (w < 1280 || h < 720) { w = 1920; h = 1080; }
        int cap = maxWidth > 0 ? Math.max(1280, Math.min(NATIVE_WIDTH, maxWidth)) : 2560;
        if (w > cap || (maxWidth > 2560 && w >= 1280)) {
            h = Math.round(h * ((float) cap / w) / 2f) * 2;
            w = cap;
        }
        w &= ~1; h &= ~1;
        return new int[]{w, h};
    }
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
