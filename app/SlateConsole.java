// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** SlatePort control console: reachable from the macOS overlay bar and the launcher. */
final class SlateConsole {
    private static final String PERF_P_CORES = "WindowServer,WindowManager,Finder";
    private SlateConsole() {}

    interface Action { void run(); }

    static void show(final Activity a) {
        if (a.isFinishing() || a.isDestroyed()) return;
        String[] items = {
            "返回 SlatePort 启动页",
            "打开应用设置",
            "性能与资源（CPU / GPU / 内存）",
            "重启 macOS",
            "关闭 macOS",
            "检查更新"
        };
        new AlertDialog.Builder(a).setTitle("SlatePort 控制台")
            .setItems(items, (d, which) -> {
                switch (which) {
                    case 0: openLauncher(a); break;
                    case 1: a.startActivity(new Intent(a, SettingsActivity.class)); break;
                    case 2: performance(a); break;
                    case 3: confirm(a, "重启 macOS", "将结束当前 macOS 会话并重新启动。未保存的文档可能丢失。", () -> restart(a)); break;
                    case 4: confirm(a, "关闭 macOS", "将结束 macOS 会话并关闭应用任务，释放其占用的内存。未保存的文档可能丢失；之后可从 SlatePort 启动页重新启动。", () -> stop(a)); break;
                    case 5: SlateUpdater.check(a, true); break;
                    default: break;
                }
            }).setNegativeButton("关闭", null).show();
    }

    static void openLauncher(Activity a) {
        a.startActivity(new Intent(a, SlateActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    private static void confirm(Activity a, String title, String message, Action action) {
        new AlertDialog.Builder(a).setTitle(title).setMessage(message)
            .setNegativeButton("取消", null)
            .setPositiveButton("确定", (d, w) -> action.run()).show();
    }

    private static void restart(final Activity a) {
        final Context app = a.getApplicationContext();
        Toast.makeText(a, "正在重启 macOS…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Kernel.restartMac(app);
            new Handler(Looper.getMainLooper()).post(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                a.startActivity(new Intent(a, MainActivity.class)
                    .setAction(MainActivity.ACTION_MAC_RESTARTED)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            });
        }, "slate-console-restart").start();
    }

    private static void stop(final Activity a) {
        final Context app = a.getApplicationContext();
        Toast.makeText(a, "正在关闭 macOS…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Kernel.shutdownAll();
            new Handler(Looper.getMainLooper()).post(() -> {
                MainActivity.closeTask();
                if (!a.isFinishing()) a.finishAndRemoveTask();
                new Handler(Looper.getMainLooper()).postDelayed(
                    () -> android.os.Process.killProcess(android.os.Process.myPid()), 300);
            });
        }, "slate-console-stop").start();
    }

    private static String size(long bytes) {
        return String.format(Locale.ROOT, "%.1f GiB", bytes / (double) (1L << 30));
    }

    private static File argsFile(Context c) {
        return new File(Kernel.home(c), "ikernel.args");
    }

    private static boolean hasLine(File f, String line) {
        try {
            if (!f.isFile()) return false;
            for (String s : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8))
                if (s.trim().equals(line)) return true;
        } catch (Exception ignored) {}
        return false;
    }

    private static void setArg(Activity a, String key, String value, boolean on) {
        File f = argsFile(a);
        try {
            List<String> lines = f.isFile()
                ? new ArrayList<>(Files.readAllLines(f.toPath(), StandardCharsets.UTF_8))
                : new ArrayList<>();
            for (int i = lines.size() - 1; i >= 0; i--) {
                if (!lines.get(i).trim().equals(key)) continue;
                lines.remove(i);
                if (value != null && i < lines.size() && lines.get(i).trim().equals(value)) lines.remove(i);
            }
            if (on) {
                lines.add(key);
                if (value != null) lines.add(value);
            }
            Files.write(f.toPath(), lines, StandardCharsets.UTF_8);
            Toast.makeText(a, "已保存；重启 macOS 后生效。", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(a, "无法写入 ikernel.args", Toast.LENGTH_LONG).show();
        }
    }

    private static void performance(final Activity a) {
        ActivityManager am = (ActivityManager) a.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        if (am != null) am.getMemoryInfo(mi);
        final Gpu.RefreshMode refresh = Gpu.RefreshMode.current(a);
        final Gpu.DriverMode driver = Gpu.DriverMode.current(a);
        final boolean overlay = PerformanceOverlay.enabled(a);
        File args = argsFile(a);
        final boolean pCore = hasLine(args, "--p-cores");
        final boolean home = hasLine(args, "--home-cores");
        String message = "内存：默认动态共享 Android 全部可用内存，不设固定上限，由系统低内存管理按需回收。\n"
            + "当前可用 " + size(mi.availMem) + " / 总内存 " + size(mi.totalMem)
            + "（低内存阈值 " + size(mi.threshold) + "）\n\n"
            + "刷新率：" + a.getString(refresh.label) + "（自动 = 不设上限，按屏幕支持的最高刷新率）\n"
            + "GPU 驱动：" + a.getString(driver.label) + "（自动会选择可用驱动）\n"
            + "性能浮层：" + (overlay ? "开" : "关") + "\n"
            + "CPU：" + (pCore ? "已开启 --p-cores " + PERF_P_CORES : "默认调度（不限制核心，所有核心可用）")
            + "；--home-cores " + (home ? "开" : "关") + "\n\n"
            + "刷新率、GPU 驱动、CPU 选项在重启 macOS 后生效；内存与 GPU 显存由系统动态分配。";
        int pad = Math.round(24 * a.getResources().getDisplayMetrics().density);
        android.widget.LinearLayout box = new android.widget.LinearLayout(a);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 3, pad, 0);
        android.widget.TextView text = new android.widget.TextView(a);
        text.setText(message); text.setTextSize(14); text.setLineSpacing(0f, 1.25f);
        box.addView(text);
        final AlertDialog[] holder = new AlertDialog[1];
        String[] labels = {
            "切换刷新率（当前 " + a.getString(refresh.label) + "）",
            "切换 GPU 驱动（当前 " + a.getString(driver.label) + "）",
            (overlay ? "关闭" : "开启") + "性能浮层",
            (pCore ? "关闭" : "开启") + " CPU 性能核心优先（" + PERF_P_CORES + "）",
            (home ? "关闭" : "开启") + "主屏响应急速调度（--home-cores）"
        };
        for (int i = 0; i < labels.length; i++) {
            final int which = i;
            android.widget.Button b = new android.widget.Button(a);
            b.setText(labels[i]); b.setAllCaps(false);
            b.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                switch (which) {
                    case 0: {
                        Gpu.RefreshMode[] all = Gpu.RefreshMode.values();
                        all[(refresh.ordinal() + 1) % all.length].save(a);
                        Toast.makeText(a, "刷新率设置已保存；重启 macOS 后生效。", Toast.LENGTH_SHORT).show();
                        break;
                    }
                    case 1: {
                        Gpu.DriverMode[] all = Gpu.DriverMode.values();
                        all[(driver.ordinal() + 1) % all.length].save(a);
                        Toast.makeText(a, "GPU 驱动设置已保存；重启 macOS 后生效。", Toast.LENGTH_SHORT).show();
                        break;
                    }
                    case 2: PerformanceOverlay.setEnabled(a, !overlay); break;
                    case 3: setArg(a, "--p-cores", PERF_P_CORES, !pCore); break;
                    case 4: setArg(a, "--home-cores", null, !home); break;
                    default: break;
                }
                performance(a);
            });
            box.addView(b);
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(a);
        scroll.addView(box);
        holder[0] = new AlertDialog.Builder(a).setTitle("性能与资源").setView(scroll)
            .setNegativeButton("关闭", null).create();
        holder[0].show();
    }
}
