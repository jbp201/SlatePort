// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.app.Activity;
import android.app.usage.StorageStatsManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.widget.Toast;
import java.io.File;
import java.util.Locale;

final class SpaceGuard {
    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("slate",Context.MODE_PRIVATE);
    }
    static int budget(Context c) {
        int saved=prefs(c).getInt("budget",96);
        int clamped=Math.max(Plan.MIN,Math.min(Plan.MAX,saved));
        return Plan.MIN+Math.round((clamped-Plan.MIN)/(float)Plan.STEP)*Plan.STEP;
    }
    static long free(Context c) { return new StatFs(c.getFilesDir().getPath()).getAvailableBytes(); }
    static String size(long n) {
        return n < 0 ? "未知" : String.format(Locale.ROOT,"%.1f GiB",n / (double)Plan.GIB);
    }
    // Per-UID query, no usage access to other apps. Android includes cache in dataBytes.
    static long used(Context c) {
        try {
            return c.getSystemService(StorageStatsManager.class).queryStatsForUid(
                c.getSystemService(StorageManager.class).getUuidForPath(c.getFilesDir()),
                Process.myUid()).getDataBytes();
        } catch (Exception unavailable) { return -1; }
    }
    static long available(Context c, long raw) {
        if (Device.current(c) != Device.MAC) return raw;
        return Plan.remaining(raw, used(c), budget(c));
    }
    static boolean canExtract(Activity a, String name) {
        File dir = IosFiles.macDownloads(a);
        long bytes = dir == null ? 0 : new File(dir, name).length();
        if (bytes > 0 && bytes <= available(a, free(a)) / 2) return true;
        Toast.makeText(a, "检查文件及预算，解包前至少预留 DMG 大小的两倍空间。", Toast.LENGTH_LONG).show();
        return false;
    }
}
