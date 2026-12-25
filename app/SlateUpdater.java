// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Checks jbp201/SlatePort GitHub releases on every launch, downloads the APK and opens the installer. */
final class SlateUpdater {
    private static final String API = "https://api.github.com/repos/jbp201/SlatePort/releases?per_page=20";
    private static final String PREFS = "slate-update";
    private static final String APK = "application/vnd.android.package-archive";
    private static boolean launched;

    private SlateUpdater() {}

    static final class Release {
        final String tag, name, notes, url, asset, digest, page;
        Release(String tag, String name, String notes, String url, String asset, String digest, String page) {
            this.tag = tag; this.name = name; this.notes = notes; this.url = url;
            this.asset = asset; this.digest = digest; this.page = page;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String currentVersion(Context c) {
        try {
            String v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            return v == null ? "0" : v;
        } catch (Exception e) { return "0"; }
    }

    private static int version(String tag) {
        String v = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
        return Plan.version(v);
    }

    /** Every launch checks once per process; the console's manual check always asks. */
    static void onLaunch(Activity a) {
        if (launched) return;
        launched = true;
        check(a, false);
    }

    static void check(final Activity a, final boolean manual) {
        final Context app = a.getApplicationContext();
        final String current = currentVersion(app);
        final Handler ui = new Handler(Looper.getMainLooper());
        if (manual) Toast.makeText(a, "正在检查 GitHub 更新…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Release found = null;
            String error = null;
            try { found = fetch(current); }
            catch (Exception e) { error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); }
            if (found != null) android.util.Log.i("SlatePortUpdate", "found " + found.tag + " (" + found.asset + ")");
            else if (error != null) android.util.Log.w("SlatePortUpdate", "check failed: " + error);
            else android.util.Log.i("SlatePortUpdate", "already latest " + current);
            final Release r = found;
            final String err = error;
            ui.post(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (r != null) { offer(a, r); return; }
                if (manual) Toast.makeText(a, err == null ? "已是最新版本 " + current : "检查更新失败：" + err, Toast.LENGTH_LONG).show();
            });
        }, "slate-update-check").start();
    }

    private static String read(InputStream in) throws Exception {
        try (InputStream i = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192]; int n;
            while ((n = i.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > 4 * 1024 * 1024) throw new Exception("GitHub 响应过大");
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static Release fetch(String current) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(API).openConnection();
        h.setConnectTimeout(8000); h.setReadTimeout(12000);
        h.setRequestProperty("Accept", "application/vnd.github+json");
        h.setRequestProperty("User-Agent", "SlatePort/" + current);
        try {
            int code = h.getResponseCode();
            if (code != 200) throw new Exception("GitHub HTTP " + code);
            JSONArray releases = new JSONArray(read(h.getInputStream()));
            Release best = null; int bestVersion = Plan.version(current);
            for (int i = 0; i < releases.length(); i++) {
                JSONObject rel = releases.getJSONObject(i);
                if (rel.optBoolean("draft", false)) continue;
                String tag = rel.optString("tag_name", "");
                int v = version(tag);
                if (v <= bestVersion) continue;
                JSONArray assets = rel.optJSONArray("assets");
                for (int j = 0; assets != null && j < assets.length(); j++) {
                    JSONObject asset = assets.getJSONObject(j);
                    String name = asset.optString("name", "");
                    if (!name.matches("(?i)SlatePort-.*\\.apk")) continue;
                    String url = asset.optString("browser_download_url", "");
                    if (!url.startsWith("https://github.com/jbp201/SlatePort/releases/download/")) continue;
                    best = new Release(tag, rel.optString("name", tag), rel.optString("body", ""), url, name,
                        asset.optString("digest", ""), rel.optString("html_url", ""));
                    bestVersion = v;
                    break;
                }
            }
            return best;
        } finally { h.disconnect(); }
    }

    private static String shorten(String s, int max) {
        if (s == null) return "";
        s = s.trim();
        return s.length() <= max ? s : s.substring(0, max) + "\n…";
    }

    private static void offer(final Activity a, final Release r) {
        String notes = shorten(r.notes, 2200);
        String message = "当前版本 " + currentVersion(a) + "  →  新版本 " + r.tag + "\n\n"
            + (notes.isEmpty() ? "（无更新说明）" : notes);
        new AlertDialog.Builder(a).setTitle("发现新版本 " + r.tag).setMessage(message)
            .setPositiveButton("下载并安装", (d, w) -> startUpdate(a, r))
            .setNegativeButton("稍后", null).show();
    }

    private static void startUpdate(Activity a, Release r) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            prefs(a).edit().putString("pending", r.tag + "\n" + r.name + "\n" + r.url + "\n" + r.asset + "\n" + r.digest + "\n" + r.page).apply();
            Toast.makeText(a, "请先允许 SlatePort 安装未知应用，返回后会自动开始下载。", Toast.LENGTH_LONG).show();
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
            } catch (Exception e) { Toast.makeText(a, "无法打开安装权限设置", Toast.LENGTH_LONG).show(); }
            return;
        }
        download(a, r);
    }

    private static Release pending(Context c) {
        String p = prefs(c).getString("pending", "");
        if (p.isEmpty()) return null;
        String[] x = p.split("\n", -1);
        if (x.length < 6 || !x[2].startsWith("https://github.com/jbp201/SlatePort/releases/download/")) return null;
        return new Release(x[0], x[1], "", x[2], x[3], x[4], x[5]);
    }

    private static void download(Activity a, Release r) {
        try {
            DownloadManager dm = (DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) throw new Exception("系统下载管理器不可用");
            String asset = r.asset.matches("[A-Za-z0-9._-]+") ? r.asset : "SlatePort-update.apk";
            File dir = a.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir == null) dir = a.getCacheDir();
            if (!dir.isDirectory() && !dir.mkdirs()) throw new Exception("无法创建下载目录");
            File dest = new File(dir, asset);
            if (dest.exists() && !dest.delete()) throw new Exception("无法替换旧更新包");
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(r.url));
            req.setTitle("SlatePort " + r.tag + " 更新包");
            req.setDescription("从 GitHub Releases 下载");
            req.setMimeType(APK);
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationUri(Uri.fromFile(dest));
            req.setAllowedOverMetered(true);
            req.setAllowedOverRoaming(true);
            long id = dm.enqueue(req);
            prefs(a).edit().putLong("download_id", id).putString("download_path", dest.getAbsolutePath())
                .putString("download_digest", r.digest).putString("download_tag", r.tag).apply();
            Toast.makeText(a, "正在下载 " + r.tag + " 更新包…", Toast.LENGTH_LONG).show();
            poll(a);
        } catch (Exception e) {
            Toast.makeText(a, "无法开始下载：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static String hash(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return sb.toString();
    }

    private static void install(Activity a, Uri uri, String tag) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, APK);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(a, "无法打开安装器：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static void poll(final Activity a) {
        if (a.isFinishing() || a.isDestroyed()) return;
        SharedPreferences p = prefs(a);
        long id = p.getLong("download_id", -1);
        if (id < 0) return;
        DownloadManager dm = (DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) return;
        boolean again = false;
        try (Cursor c = dm.query(new DownloadManager.Query().setFilterById(id))) {
            if (c != null && c.moveToFirst()) {
                int status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    p.edit().remove("download_id").apply();
                    String tag = p.getString("download_tag", "");
                    String digest = p.getString("download_digest", "");
                    String path = p.getString("download_path", "");
                    if (digest != null && digest.startsWith("sha256:") && !path.isEmpty()) {
                        try {
                            if (!hash(new File(path)).equalsIgnoreCase(digest.substring(7))) {
                                Toast.makeText(a, "更新包校验失败，已丢弃", Toast.LENGTH_LONG).show();
                                new File(path).delete();
                                return;
                            }
                        } catch (Exception e) {
                            Toast.makeText(a, "无法校验更新包：" + e.getMessage(), Toast.LENGTH_LONG).show();
                            return;
                        }
                    }
                    Uri uri = dm.getUriForDownloadedFile(id);
                    if (uri == null) { Toast.makeText(a, "下载管理器没有返回安装文件", Toast.LENGTH_LONG).show(); return; }
                    install(a, uri, tag);
                } else if (status == DownloadManager.STATUS_FAILED) {
                    p.edit().remove("download_id").apply();
                    int reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                    Toast.makeText(a, "更新包下载失败（原因 " + reason + "）", Toast.LENGTH_LONG).show();
                } else {
                    again = true;
                }
            } else {
                p.edit().remove("download_id").apply();
            }
        } catch (Exception ignored) {}
        if (again) new Handler(Looper.getMainLooper()).postDelayed(() -> poll(a), 1000);
    }

    static void onResume(Activity a) {
        Release r = pending(a);
        if (r != null && (Build.VERSION.SDK_INT < 26 || a.getPackageManager().canRequestPackageInstalls())) {
            prefs(a).edit().remove("pending").apply();
            download(a, r);
        }
        poll(a);
    }
}
