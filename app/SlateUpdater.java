// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.app.Activity;
import android.app.Dialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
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

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.jbp201.slateport.SlateActivity.BG;
import static io.github.jbp201.slateport.SlateActivity.CARD;
import static io.github.jbp201.slateport.SlateActivity.FG;
import static io.github.jbp201.slateport.SlateActivity.INK;
import static io.github.jbp201.slateport.SlateActivity.MINT;
import static io.github.jbp201.slateport.SlateActivity.MUTED;

/** Checks jbp201/SlatePort GitHub releases on every launch, downloads the APK and opens the installer. */
final class SlateUpdater {
    private static final String API = "https://api.github.com/repos/jbp201/SlatePort/releases?per_page=20";
    private static final String PREFS = "slate-update";
    private static final String APK = "application/vnd.android.package-archive";
    private static final int MAX_DOWNLOAD_RETRIES = 24;
    private static final Handler POLL_HANDLER = new Handler(Looper.getMainLooper());
    private static final PollGate POLL_GATE = new PollGate();
    private static Runnable pollTask;
    private static Activity pollHost;
    private static Activity resumedActivity;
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

    /** Release notes are Markdown on GitHub but plain text in the dialog. */
    private static String plainNotes(String s) {
        if (s == null) return "";
        StringBuilder visible = new StringBuilder();
        for (String line : s.replace("\r", "").split("\n")) {
            String trimmed = line.trim();
            // The dialog is for what changed; download instructions stay on the GitHub release page.
            if (trimmed.matches("(?i)^#{1,6}\\s*(下载|校验值).*$")) break;
            // The installer checks the digest itself; a 64-character hash only clutters the dialog.
            if (trimmed.matches(".*[0-9a-fA-F]{64}.*")) continue;
            visible.append(line).append('\n');
        }
        String t = visible.toString().replace("**", "").replace("`", "");
        t = t.replaceFirst("(?s)^\\s*#\\s+SlatePort[^\\n]*\\n+", "");
        t = t.replaceAll("(?m)^\\s{0,3}#{1,6}\\s*", "");
        t = t.replaceAll("(?m)^\\s*[-*+]\\s+", "• ");
        t = t.replaceAll("\\[([^\\]]+)\\]\\([^)]*\\)", "$1");
        return t.replaceAll("\\n{3,}", "\n\n").trim();
    }

    private static void offer(final Activity a, final Release r) {
        String notes = shorten(plainNotes(r.notes), 1800);
        Dialog dialog = new Dialog(a, android.R.style.Theme_Material_Dialog_NoActionBar);
        dialog.setTitle("发现新版本 " + r.tag);
        dialog.setCanceledOnTouchOutside(true);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(rounded(a, BG, 24));
        window.setDimAmount(0.56f);

        int width = Math.min(520, a.getResources().getConfiguration().screenWidthDp - 32);
        int inset = dp(a, width < 400 ? 16 : 24);
        LinearLayout sheet = new LinearLayout(a);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(inset, inset, inset, inset);

        // Let the title scroll with the notes on short displays. Only the actions stay pinned.
        ScrollView scroll = new ScrollView(a) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int height = Math.min(dp(a, 420), MeasureSpec.getSize(heightSpec));
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
            }
        };
        sheet.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, MATCH_PARENT, WRAP_CONTENT);

        TextView title = new TextView(a);
        title.setText("SlatePort 更新");
        title.setTextColor(FG);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextSize(20);
        content.addView(title);

        String current = currentVersion(a);
        SpannableStringBuilder versions = new SpannableStringBuilder("当前版本 " + current + "   →   ");
        int start = versions.length();
        versions.append(r.tag);
        versions.setSpan(new ForegroundColorSpan(MINT), start, versions.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        versions.setSpan(new RelativeSizeSpan(1.5f), start, versions.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        versions.setSpan(new StyleSpan(Typeface.BOLD), start, versions.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView comparison = new TextView(a);
        comparison.setText(versions);
        comparison.setTextColor(MUTED);
        comparison.setTextSize(14);
        comparison.setContentDescription("当前版本 " + current + "，新版本 " + r.tag);
        comparison.setPadding(0, dp(a, 4), 0, dp(a, 16));
        content.addView(comparison);

        TextView body = new TextView(a);
        body.setBackground(rounded(a, CARD, 18));
        int padding = dp(a, 16);
        body.setPadding(padding, padding, padding, padding);
        body.setText(notes.isEmpty() ? "暂无更新说明" : notes);
        body.setTextColor(notes.isEmpty() ? MUTED : FG);
        body.setTextSize(15);
        body.setLineSpacing(dp(a, 5), 1);
        body.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);
        body.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        content.addView(body, MATCH_PARENT, WRAP_CONTENT);

        LinearLayout actions = new LinearLayout(a);
        actions.setBaselineAligned(false);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(a, 18), 0, 0);
        Button later = updateButton(a, "稍后", CARD, MUTED);
        later.setOnClickListener(v -> dialog.dismiss());
        Button install = updateButton(a, "下载并安装", MINT, INK);
        install.setOnClickListener(v -> {
            dialog.dismiss();
            startUpdate(a, r);
        });
        // Content-sized buttons keep their 50dp minimum and can grow when text wraps at large font sizes.
        actions.addView(later, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        LinearLayout.LayoutParams installParams = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1.8f);
        installParams.setMarginStart(dp(a, 12));
        actions.addView(install, installParams);
        sheet.addView(actions, MATCH_PARENT, WRAP_CONTENT);
        dialog.setContentView(sheet);
        window.setLayout(dp(a, width), WRAP_CONTENT);
        dialog.show();
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable rounded(Context context, int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(context, radius));
        return background;
    }

    private static Button updateButton(Context context, String text, int background, int foreground) {
        Button button = new Button(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setSingleLine(false);
        button.setTextColor(foreground);
        button.setTextSize(16);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(context, 50));
        button.setPadding(dp(context, 8), dp(context, 10), dp(context, 8), dp(context, 10));
        button.setStateListAnimator(null);
        button.setBackgroundTintList(null);
        int ripple = background == MINT ? 0x33000000 : 0x338ae1c4;
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                rounded(context, background, 15), null));
        return button;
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
        prefs(a).edit().remove("download_retries").apply();
        download(a, r);
    }

    private static Release pending(Context c) {
        String p = prefs(c).getString("pending", "");
        if (p.isEmpty()) return null;
        String[] x = p.split("\n", -1);
        if (x.length < 6 || !x[2].startsWith("https://github.com/jbp201/SlatePort/releases/download/")) return null;
        return new Release(x[0], x[1], "", x[2], x[3], x[4], x[5]);
    }

    private static Release currentDownload(Context c) {
        SharedPreferences p = prefs(c);
        String url = p.getString("download_url", "");
        if (!url.startsWith("https://github.com/jbp201/SlatePort/releases/download/")) return null;
        return new Release(p.getString("download_tag", ""), p.getString("download_name", ""), "", url,
            p.getString("download_asset", ""), p.getString("download_digest", ""), p.getString("download_page", ""));
    }

    private static void clearDownload(SharedPreferences p) {
        p.edit().remove("download_id").remove("download_path").remove("download_digest")
            .remove("download_tag").remove("download_url").remove("download_name")
            .remove("download_asset").remove("download_page").remove("download_retries")
            .remove("download_last_bytes").remove("download_last_time").apply();
    }

    /** Update APKs live in the app's private external download folder; keep only the file being fetched. */
    private static void pruneOldPackages(File dir, File keep) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String name = f.getName();
            if (!f.isFile() || f.equals(keep) || !name.startsWith("SlatePort-") || !name.endsWith(".apk")) continue;
            if (f.delete()) android.util.Log.i("SlatePortUpdate", "removed old update package " + name);
        }
    }

    private static void download(Activity a, Release r) {
        try {
            DownloadManager dm = (DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) throw new Exception("系统下载管理器不可用");
            SharedPreferences p = prefs(a);
            long old = p.getLong("download_id", -1);
            if (old >= 0) try { dm.remove(old); } catch (Exception ignored) {}
            String asset = r.asset.matches("[A-Za-z0-9._-]+") ? r.asset : "SlatePort-update.apk";
            File dir = a.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir == null) dir = a.getCacheDir();
            if (!dir.isDirectory() && !dir.mkdirs()) throw new Exception("无法创建下载目录");
            File dest = new File(dir, asset);
            pruneOldPackages(dir, dest);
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
            long now = System.currentTimeMillis();
            int attempt = p.getInt("download_retries", 0);
            p.edit().putLong("download_id", id).putString("download_path", dest.getAbsolutePath())
                .putString("download_digest", r.digest).putString("download_tag", r.tag)
                .putString("download_url", r.url).putString("download_name", r.name)
                .putString("download_asset", r.asset).putString("download_page", r.page)
                .putLong("download_last_bytes", -1).putLong("download_last_time", now).apply();
            android.util.Log.i("SlatePortUpdate", "download started id=" + id + " attempt=" + (attempt + 1));
            if (attempt == 0) Toast.makeText(a, "正在下载 " + r.tag + " 更新包…", Toast.LENGTH_LONG).show();
            poll(a);
        } catch (Exception e) {
            Toast.makeText(a, "无法开始下载：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** GitHub connections on mobile networks can drop mid-stream. Re-enqueue instead of waiting forever. */
    private static void retryDownload(final Activity a, String why) {
        final SharedPreferences p = prefs(a);
        final Release r = currentDownload(a);
        int retries = p.getInt("download_retries", 0);
        long old = p.getLong("download_id", -1);
        DownloadManager dm = (DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm != null && old >= 0) try { dm.remove(old); } catch (Exception ignored) {}
        if (r == null) {
            clearDownload(p);
            return;
        }
        if (retries >= MAX_DOWNLOAD_RETRIES) {
            android.util.Log.w("SlatePortUpdate", "download stopped after " + retries + " retries: " + why);
            clearDownload(p);
            Toast.makeText(a, "更新包下载多次中断，请检查网络后在控制台重新检查更新", Toast.LENGTH_LONG).show();
            return;
        }
        final int next = retries + 1;
        p.edit().putInt("download_retries", next).remove("download_id")
            .putLong("download_last_bytes", -1).putLong("download_last_time", 0).apply();
        android.util.Log.w("SlatePortUpdate", "download retry " + next + " after " + why);
        Toast.makeText(a, "更新下载中断，正在重试（" + next + "）…", Toast.LENGTH_SHORT).show();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!a.isFinishing() && !a.isDestroyed()) download(a, r);
        }, Math.min(1000L * next, 6000L));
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
        if (a != resumedActivity || a.isFinishing() || a.isDestroyed()) return;
        final SharedPreferences p = prefs(a);
        long id = p.getLong("download_id", -1);
        if (id < 0) return;
        DownloadManager dm = (DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) return;
        boolean again = false;
        try (Cursor c = dm.query(new DownloadManager.Query().setFilterById(id))) {
            if (c != null && c.moveToFirst()) {
                int status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                long now = System.currentTimeMillis();
                long lastTime = p.getLong("download_last_time", now);
                if (lastTime <= 0) {
                    lastTime = now;
                    p.edit().putLong("download_last_time", now).apply();
                }
                int bytesColumn = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR);
                long bytes = bytesColumn >= 0 && !c.isNull(bytesColumn) ? c.getLong(bytesColumn) : -1;
                long lastBytes = p.getLong("download_last_bytes", -1);
                if (bytes >= 0 && bytes != lastBytes) {
                    lastTime = now;
                    p.edit().putLong("download_last_bytes", bytes).putLong("download_last_time", now).apply();
                }
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    String tag = p.getString("download_tag", "");
                    String digest = p.getString("download_digest", "");
                    String path = p.getString("download_path", "");
                    clearDownload(p);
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
                    android.util.Log.i("SlatePortUpdate", "download verified and installer opened for " + tag);
                    install(a, uri, tag);
                } else if (status == DownloadManager.STATUS_FAILED) {
                    int reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                    retryDownload(a, "DownloadManager status FAILED reason=" + reason);
                    return;
                } else {
                    long limit = status == DownloadManager.STATUS_PAUSED ? 8000L
                        : status == DownloadManager.STATUS_PENDING ? 15000L : 30000L;
                    if (now - lastTime > limit) {
                        retryDownload(a, "status=" + status + " bytes=" + bytes + " no progress for " + (now - lastTime) + "ms");
                        return;
                    }
                    again = true;
                }
            } else {
                retryDownload(a, "download row missing");
                return;
            }
        } catch (Exception e) {
            android.util.Log.w("SlatePortUpdate", "download poll: " + e);
            again = true;
        }
        if (again) schedulePoll(a);
    }

    private static void schedulePoll(Activity a) {
        if (a != resumedActivity) return;
        if (!POLL_GATE.schedule()) return;
        pollHost = a;
        Runnable task = () -> {
            if (pollHost != a) return;
            pollTask = null;
            pollHost = null;
            POLL_GATE.fired();
            poll(a);
        };
        pollTask = task;
        POLL_HANDLER.postDelayed(task, 1000);
    }

    static void onPause(Activity a) {
        if (resumedActivity == a) resumedActivity = null;
        if (pollHost != a) return;
        if (pollTask != null) POLL_HANDLER.removeCallbacks(pollTask);
        pollTask = null;
        pollHost = null;
        POLL_GATE.cancel();
    }

    static void onResume(Activity a) {
        if (pollHost != null && pollHost != a) onPause(pollHost);
        resumedActivity = a;
        SharedPreferences p = prefs(a);
        int installed = version(currentVersion(a));
        Release r = pending(a);
        if (r != null) {
            if (version(r.tag) <= installed) {
                // A manual install or a newer release overtook a permission-gated update.
                p.edit().remove("pending").apply();
            } else if (Build.VERSION.SDK_INT < 26 || a.getPackageManager().canRequestPackageInstalls()) {
                p.edit().remove("pending").remove("download_retries").remove("download_id").apply();
                download(a, r);
                return;
            }
        }
        if (p.getLong("download_id", -1) < 0) {
            Release interrupted = currentDownload(a);
            if (interrupted != null) {
                if (version(interrupted.tag) <= installed) {
                    clearDownload(p);
                } else if (Build.VERSION.SDK_INT < 26 || a.getPackageManager().canRequestPackageInstalls()) {
                    download(a, interrupted);
                    return;
                }
            }
        }
        if (p.getLong("download_id", -1) < 0 && currentDownload(a) == null) {
            File dir = a.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir != null && dir.isDirectory()) pruneOldPackages(dir, null);
        }
        poll(a);
    }
}
