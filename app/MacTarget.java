// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.app.Activity;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.ParcelFileDescriptor;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** One active Mac at a time. Each immutable device profile owns a different private home. */
final class MacTarget {
    static final String DEFAULT = "26B131", LATEST = "26C91";
    private static final String PREF = "mac-build";
    private static boolean switching; // Main thread, shared with DownloadService.onStartCommand.

    static boolean available() { return Device.HAS_MAC_26C91; }
    static String current() { return Device.MAC.build; }
    static boolean switching() { return switching; }

    private static Device profile(String build) {
        if (DEFAULT.equals(build)) return Device.MAC_DEFAULT;
        if (LATEST.equals(build)) return Device.MAC_LATEST;
        throw new IllegalArgumentException("Unknown Mac build " + build);
    }

    static String version(String build) { return profile(build).version; }
    static boolean installed(Context c, String build) { return profile(build).installed(c); }

    static void restore(Context c) {
        if (available() && LATEST.equals(SpaceGuard.prefs(c).getString(PREF, DEFAULT)))
            Device.useMac(Device.MAC_LATEST);
    }

    /** Called from the version panel. Never stop a running guest to switch profiles. */
    static void select(Activity activity, String build, Runnable onSelected) {
        if (switching) return;
        if (current().equals(build)) {
            onSelected.run();
            return;
        }
        if (!available() || DownloadService.running() || Installer.busy() || MacApps.extracting()) {
            Toast.makeText(activity, "当前无法切换，请先结束下载或安装任务", Toast.LENGTH_LONG).show();
            return;
        }
        Device target = profile(build);
        switching = true;
        Context app = activity.getApplicationContext();
        new Thread(() -> {
            String error = switchWhenIdle(app, target);
            activity.runOnUiThread(() -> {
                switching = false;
                if (error != null) Toast.makeText(app, error, Toast.LENGTH_LONG).show();
                else if (!activity.isFinishing() && !activity.isDestroyed()) onSelected.run();
            });
        }, "Mac version").start();
    }

    private static String switchWhenIdle(Context c, Device target) {
        synchronized (Kernel.class) {
            if (Kernel.probeRunningMacPanelSpec(c) != null)
                return "请先在控制台关闭正在运行的 macOS，再切换版本";
            if (!SpaceGuard.prefs(c).edit().putString(PREF, target.build).commit())
                return "无法保存所选版本";
            Device.useMac(target);
            resetProgress(c);
        }
        IosFiles.rootsChanged(c);
        return null;
    }

    // The service posts its first notification before the download worker starts.
    static void resetProgress(Context c) {
        FirmwareDownload.Status download = FirmwareDownload.status;
        download.phase = FirmwareDownload.Phase.IDLE;
        download.done = FirmwareDownload.have(c);
        download.speed = 0;
        download.retryIn = 0;
        download.noSpace = false;
        download.error = null;
        FirmwareInstall.Status install = FirmwareInstall.status;
        install.phase = FirmwareInstall.Phase.IDLE;
        install.step = -1;
        install.done = install.startedAt = 0;
        install.error = null;
    }

    static boolean canPrepare(Context c) {
        File home = Kernel.home(c);
        return available() && Device.current(c) == Device.MAC_LATEST
                && home.equals(new File(c.getFilesDir(), "mac-26C91"))
                && Files.isDirectory(home.toPath(), LinkOption.NOFOLLOW_LINKS)
                && Files.notExists(new File(home, "root").toPath(), LinkOption.NOFOLLOW_LINKS)
                && !pendingLocal(home)
                && Files.notExists(new File(home, "root.new").toPath(), LinkOption.NOFOLLOW_LINKS);
    }

    static String prepareProblem(Context c, boolean local) {
        if (!canPrepare(c)) return "26C91 目录已有系统或暂存数据，请先在向导内检查";
        File firmware = FirmwareDownload.dir(c);
        if (Files.isSymbolicLink(firmware.toPath())) return "无法使用链接的固件目录";
        if (local) {
            if (!firmware.exists()) return null;
            String[] entries = firmware.list();
            return entries != null && entries.length == 0 ? null : "本地安装需要空的 26C91 固件目录";
        }
        if (!FirmwareDownload.downloaded(c)) {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
            if (n == null || !n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || !n.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    || !n.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
                return "请连接可用的非计费 Wi-Fi 后再下载 26C91";
        }
        return null;
    }

    /** Read only the main staged cache identifier for local diagnostics. */
    static String cacheUuid(Context c) {
        File staging = new File(new File(c.getFilesDir(), "mac-26C91"), "root.new");
        File cache = new File(staging,
                "System/Volumes/Preboot/Cryptexes/OS/System/Library/dyld/dyld_shared_cache_arm64e");
        if (!Files.isDirectory(staging.toPath(), LinkOption.NOFOLLOW_LINKS)
                || !Files.isRegularFile(cache.toPath(), LinkOption.NOFOLLOW_LINKS))
            return null;
        byte[] uuid = new byte[16];
        try (RandomAccessFile file = new RandomAccessFile(cache, "r")) {
            if (file.length() < 0x68) return null;
            file.seek(0x58);
            file.readFully(uuid);
        } catch (IOException error) { return null; }
        StringBuilder id = new StringBuilder(36);
        for (int i = 0; i < uuid.length; i++) {
            id.append(String.format(java.util.Locale.ROOT, "%02x", uuid[i] & 0xff));
        }
        return id.toString();
    }

    // Set only after the user-selected IPSW passed the full digest check and the directory was empty.
    static File localMarker(File home) { return new File(home, "installing-local-26C91"); }

    static boolean pendingLocal(File home) {
        return Device.MAC == Device.MAC_LATEST && Files.isRegularFile(localMarker(home).toPath(),
                LinkOption.NOFOLLOW_LINKS);
    }

    /** Only called after confirmation in the setup guide. Keep all downloaded and original files. */
    static void clearUnfinished(File home) throws IOException {
        if (Device.MAC != Device.MAC_LATEST) {
            FirmwareStaging.clear(home);
            return;
        }
        if (!Files.isDirectory(home.toPath(), LinkOption.NOFOLLOW_LINKS)
                || !Files.notExists(new File(home, "root").toPath(), LinkOption.NOFOLLOW_LINKS))
            throw new IOException("已有系统目录，未清理");
        if (pendingLocal(home)) {
            File scratch = new File(home, "firmware");
            if (Files.isDirectory(scratch.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                String[] files = scratch.list();
                if (files != null && files.length > 0)
                    Files.move(scratch.toPath(), new File(home, "local-failed-" + System.nanoTime()).toPath());
            }
            Files.delete(localMarker(home).toPath());
        }
        if (FirmwareStaging.exists(home)) FirmwareStaging.clear(home);
    }

    /** Additional checks after the normal ZIP64 parser has checked the requested member count. */
    static boolean matches(List<FirmwareDownload.Member> plan) {
        Set<String> seen = new HashSet<>();
        List<String> names = java.util.Arrays.asList(Device.MAC_LATEST.members);
        for (FirmwareDownload.Member m : plan) {
            int i = names.indexOf(m.name);
            if (i < 0 || !seen.add(m.name) || m.method != Device.MAC_METHOD[i]
                    || m.crc != Device.MAC_CRC[i] || m.size != Device.MAC_SIZE[i]
                    || m.compressedSize != Device.MAC_LATEST.sizes[i]
                    || m.header != Device.MAC_HEADER[i] || m.data != Device.MAC_OFFSET[i]) return false;
        }
        return true;
    }

    // The duplicate shares the original offset. FirmwareInstall rewinds before descriptor handoff.
    static void checkLocal(ParcelFileDescriptor fd, BooleanSupplier stopped) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
        long size = 0;
        byte[] buffer = new byte[1 << 20];
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(
                ParcelFileDescriptor.dup(fd.getFileDescriptor()))) {
            for (int n; (n = in.read(buffer)) > 0;) {
                size += n;
                if (stopped.getAsBoolean() || size > Device.MAC_LATEST.ipswSize)
                    throw new IOException("26C91 IPSW 校验已中止或长度不符");
                digest.update(buffer, 0, n);
            }
        }
        if (size != Device.MAC_LATEST.ipswSize || !MessageDigest.isEqual(digest.digest(), Device.MAC_SHA256))
            throw new IOException("请选择完整且校验通过的 26C91 IPSW");
    }
}
