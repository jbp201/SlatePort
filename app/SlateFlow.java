// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.app.Activity;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/** One foreground setup session. No boot receiver, metered auto-retry or silent permissions. */
final class SlateFlow {
    static final String AUTO = "slate.auto", BOOT = "slate.boot";
    static boolean unmetered(Activity a) {
        ConnectivityManager cm = a.getSystemService(ConnectivityManager.class);
        NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
        return n != null && n.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                && n.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
    }
    static boolean autoDownload(Activity a, Runnable render) {
        Intent intent = a.getIntent();
        if (!intent.getBooleanExtra(AUTO,false) || Device.current(a) != Device.MAC) return false;
        intent.removeExtra(AUTO);
        if (!Plan.auto(true, unmetered(a), Kernel.hasFirmware(a), DownloadService.running(),
                Setup.freeStorage(a), Setup.storageNeeded(a))) {
            Toast.makeText(a, "未自动下载，请核对非计费网络和可用空间。", Toast.LENGTH_LONG).show();
            return false;
        }
        DownloadService.start(a);
        FirmwareDownload.status.phase = FirmwareDownload.Phase.CONNECTING;
        FirmwareInstall.status.phase = FirmwareInstall.Phase.IDLE;
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!a.isFinishing() && !a.isDestroyed()) render.run();
        }, 200);
        return true;
    }
    static boolean ready(Activity a) {
        if (Device.current(a) != Device.MAC || DownloadService.running() ||
                !Kernel.hasFirmware(a) || !a.getIntent().getBooleanExtra(BOOT,false) ||
                FirmwareInstall.status.phase != FirmwareInstall.Phase.DONE ||
                Setup.phantom(a) == Setup.Phantom.ON) return false;
        a.getIntent().removeExtra(BOOT);
        if (a.isFinishing() || a.isDestroyed()) return false;
        Setup.markDone(a);
        a.startActivity(new Intent(a, MainActivity.class));
        a.finish();
        return true;
    }
}
