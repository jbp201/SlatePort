// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static io.github.jbp201.slateport.SlateActivity.BG;
import static io.github.jbp201.slateport.SlateActivity.CARD;
import static io.github.jbp201.slateport.SlateActivity.FG;
import static io.github.jbp201.slateport.SlateActivity.INK;
import static io.github.jbp201.slateport.SlateActivity.MINT;
import static io.github.jbp201.slateport.SlateActivity.MUTED;
import static io.github.jbp201.slateport.SlateActivity.PEACH;

/** One modal surface shared by the launcher and the macOS overlay. */
final class SlateConsole extends Dialog {
    private static final String PERF_P_CORES = "WindowServer,WindowManager,Finder";
    private static final int LINE = 0x19ffffff;
    private static final int GREEN_SURFACE = 0xff193b39;
    private static final int PEACH_SURFACE = 0xff352c2a;
    private final Activity host;
    private final int inset;
    private final LinearLayout header;
    private final LinearLayout body;
    private final ScrollView scroll;
    private boolean childPage;

    interface Action { void run(); }

    static void show(Activity a) {
        if (!a.isFinishing() && !a.isDestroyed()) new SlateConsole(a).show();
    }

    private SlateConsole(Activity activity) {
        super(activity, android.R.style.Theme_Material_Dialog_NoActionBar);
        host = activity;
        inset = dp(activity.getResources().getConfiguration().screenWidthDp < 480 ? 16 : 24);
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(0.56f);
        window.setWindowAnimations(0);
        setCanceledOnTouchOutside(true);

        // Limit the sheet, not the text. A short window scrolls below the fixed header.
        LinearLayout sheet = new LinearLayout(getContext()) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int width = Math.min(dp(548), MeasureSpec.getSize(widthSpec) - dp(32));
                int height = MeasureSpec.getSize(heightSpec) - dp(32);
                super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
            }
        };
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable surface = shape(BG, 24);
        surface.setStroke(dp(1), LINE);
        sheet.setBackground(surface);
        sheet.setClipToOutline(true);
        header = row();
        header.setPadding(inset - dp(6), dp(12), inset - dp(6), dp(12));
        sheet.addView(header, MATCH_PARENT, WRAP_CONTENT);
        scroll = new ScrollView(getContext());
        body = column();
        body.setPadding(inset, 0, inset, inset);
        scroll.addView(body, MATCH_PARENT, WRAP_CONTENT);
        sheet.addView(scroll, MATCH_PARENT, WRAP_CONTENT);

        FrameLayout backdrop = new FrameLayout(getContext());
        backdrop.setOnClickListener(v -> cancel());
        backdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        sheet.setClickable(true);
        backdrop.addView(sheet, new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER));
        setContentView(backdrop);
        window.setLayout(MATCH_PARENT, MATCH_PARENT);
        mainPage();
    }

    @Override public void onBackPressed() {
        if (childPage) mainPage();
        else super.onBackPressed();
    }

    @Override protected void onStart() {
        super.onStart();
        animatePage();
    }

    @Override protected void onStop() {
        resetPageMotion();
        super.onStop();
    }

    private void resetPageMotion() {
        body.animate().cancel();
        body.setAlpha(1);
        body.setTranslationY(0);
    }

    private void animatePage() {
        resetPageMotion();
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        body.setAlpha(0.6f);
        body.setTranslationY(dp(8));
        body.animate().alpha(1).translationY(0).setDuration(150).start();
    }

    private int dp(int value) {
        return Math.round(value * host.getResources().getDisplayMetrics().density);
    }

    private LinearLayout column() {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    private LinearLayout row() {
        LinearLayout box = new LinearLayout(getContext());
        box.setGravity(Gravity.CENTER_VERTICAL);
        return box;
    }

    private void add(View child, int gap) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        params.topMargin = dp(gap);
        body.addView(child, params);
    }

    private void flex(LinearLayout group, View child) {
        group.addView(child, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }

    private TextView label(String value, int sp, int color) {
        TextView text = new TextView(getContext());
        text.setText(value);
        text.setTextSize(sp);
        text.setTextColor(color);
        text.setIncludeFontPadding(false);
        text.setLineSpacing(dp(3), 1);
        text.setTypeface(Typeface.create(sp >= 16 ? "sans-serif-medium" : "sans-serif", 0));
        return text;
    }

    private void actionable(View view, String description, int radius, Action action) {
        view.setFocusable(true);
        view.setContentDescription(description);
        view.setForeground(new RippleDrawable(ColorStateList.valueOf(0x388ae1c4),
                null, shape(Color.WHITE, radius)));
        view.setOnClickListener(v -> action.run());
    }

    private ImageView icon(int drawable, int tint) {
        ImageView image = new ImageView(getContext());
        image.setImageResource(drawable);
        image.setColorFilter(tint);
        return image;
    }

    private void page(String title, boolean child) {
        childPage = child;
        setTitle(title);
        header.removeAllViews();
        body.removeAllViews();
        scroll.scrollTo(0, 0);
        ImageView lead = new ImageView(getContext());
        if (child) {
            lead.setImageResource(R.drawable.ic_ui_back);
            lead.setColorFilter(MINT);
            lead.setPadding(dp(12),dp(12),dp(12),dp(12));
            actionable(lead, "返回控制台", 24, this::mainPage);
        } else {
            lead.setImageResource(R.drawable.ic_launcher_foreground);
        }
        header.addView(lead, dp(48), dp(48));
        TextView heading = label(title, 21, FG);
        heading.setPadding(dp(4),0,dp(4),0);
        flex(header, heading);

        ImageView close = new ImageView(getContext());
        Path cross = new Path();
        cross.moveTo(6,6); cross.lineTo(18,18);
        cross.moveTo(6,18); cross.lineTo(18,6);
        close.setImageDrawable(stroke(cross, MUTED));
        close.setPadding(dp(13),dp(13),dp(13),dp(13));
        close.setBackground(shape(CARD, 24));
        actionable(close, "关闭控制台", 24, this::dismiss);
        header.addView(close, dp(48), dp(48));
        if (isShowing()) animatePage();
    }

    private ShapeDrawable stroke(Path path, int color) {
        ShapeDrawable drawable = new ShapeDrawable(new PathShape(path, 24, 24));
        drawable.setIntrinsicWidth(dp(24));
        drawable.setIntrinsicHeight(dp(24));
        Paint pen = drawable.getPaint();
        pen.setColor(color);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(2);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeJoin(Paint.Join.ROUND);
        return drawable;
    }

    private LinearLayout card(int gap) {
        LinearLayout card = column();
        card.setBackground(shape(CARD, 20));
        card.setClipToOutline(true);
        add(card, gap);
        return card;
    }

    private void divider(LinearLayout card, int left) {
        View rule = new View(getContext());
        rule.setBackgroundColor(LINE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH_PARENT, 1);
        params.setMargins(dp(left),0,dp(18),0);
        card.addView(rule, params);
    }

    private void leave(Action action) {
        dismiss();
        action.run();
    }

    private void mainPage() {
        page("SlatePort 控制台", false);
        FrameLayout feature = new FrameLayout(getContext());
        feature.setBackground(shape(CARD, 20));
        feature.setClipToOutline(true);
        feature.addView(new CoastView(host), new FrameLayout.LayoutParams(dp(224), MATCH_PARENT, Gravity.END));
        View fade = new View(getContext());
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{CARD, 0xe614242d, 0x0014242d}));
        feature.addView(fade, new FrameLayout.LayoutParams(dp(224), MATCH_PARENT, Gravity.END));

        LinearLayout info = column();
        info.setMinimumHeight(dp(112));
        info.setGravity(Gravity.CENTER_VERTICAL);
        info.setPadding(dp(20),dp(18),dp(16),dp(18));
        LinearLayout link = row();
        link.addView(label("性能与资源", 19, FG));
        link.addView(icon(R.drawable.ic_ui_chevron, MINT), dp(22), dp(22));
        info.addView(link);
        TextView summary = label("内存、图形与 CPU 调度", 14, MUTED);
        summary.setPadding(0,dp(8),0,0);
        info.addView(summary);
        feature.addView(info, MATCH_PARENT, WRAP_CONTENT);
        actionable(feature, "性能与资源", 20, this::performance);
        add(feature, 0);

        LinearLayout menu = card(14);
        if (host instanceof MainActivity) {
            MainActivity session = (MainActivity) host;
            navigation(menu, icon(R.drawable.ic_ui_home_diagnostics, MINT), "显示连接状态",
                    () -> session.showDisplayStatus(this));
            Path home = new Path();
            home.moveTo(3,10); home.lineTo(12,3); home.lineTo(21,10);
            home.lineTo(21,20); home.lineTo(15,20); home.lineTo(15,14);
            home.lineTo(9,14); home.lineTo(9,20); home.lineTo(3,20); home.close();
            ImageView homeIcon = new ImageView(getContext());
            homeIcon.setImageDrawable(stroke(home, MINT));
            navigation(menu, homeIcon, "返回启动页", () -> leave(session::returnToLauncher));
        }
        navigation(menu, icon(R.drawable.ic_ui_home_controls, MINT), "应用设置",
                () -> leave(() -> host.startActivity(new Intent(host, SettingsActivity.class))));
        navigation(menu, icon(R.drawable.ic_ui_home_update, MINT), "检查更新",
                () -> leave(() -> SlateUpdater.check(host, true)));

        Path restartArc = new Path();
        restartArc.addArc(4,4,20,20,-145,290);
        restartArc.moveTo(5.5f,3); restartArc.lineTo(5.5f,8); restartArc.lineTo(10.5f,8);
        ImageView restartIcon = new ImageView(getContext());
        restartIcon.setImageDrawable(stroke(restartArc, MINT));
        View restart = button("重启 macOS", restartIcon, GREEN_SURFACE, MINT,
                () -> confirm("重启 macOS", "重启将结束当前会话，未保存的文档可能丢失。", "重启", MINT, () -> restart(host)));
        View stop = button("关闭 macOS", icon(R.drawable.ic_ui_home_vm, PEACH), PEACH_SURFACE, PEACH,
                () -> confirm("关闭 macOS", "关闭将结束会话并释放内存，未保存的文档可能丢失。之后可从启动页重新启动。", "关闭", PEACH, () -> stop(host)));
        addButtons(restart, stop, 18);
    }

    private void navigation(LinearLayout menu, ImageView icon, String title, Action action) {
        if (menu.getChildCount() > 0) divider(menu, 54);
        LinearLayout item = row();
        item.setMinimumHeight(dp(60));
        item.setPadding(dp(18),dp(12),dp(14),dp(12));
        item.addView(icon, dp(23), dp(23));
        TextView text = label(title,16,FG);
        text.setPadding(dp(13),0,dp(8),0);
        flex(item, text);
        item.addView(icon(R.drawable.ic_ui_chevron, MUTED), dp(20), dp(20));
        actionable(item, title, 0, action);
        menu.addView(item, MATCH_PARENT, WRAP_CONTENT);
    }

    private boolean stackControls() {
        android.content.res.Configuration config = host.getResources().getConfiguration();
        return config.screenWidthDp < 400 || config.fontScale >= 1.3f;
    }

    private void addButtons(View first, View second, int gap) {
        if (stackControls()) {
            add(first, gap);
            add(second, 8);
            return;
        }
        LinearLayout buttons = row();
        flex(buttons, first);
        buttons.addView(new View(getContext()), dp(12), 1);
        flex(buttons, second);
        add(buttons, gap);
    }

    private LinearLayout button(String title, ImageView image, int bg, int color, Action action) {
        LinearLayout button = row();
        button.setGravity(Gravity.CENTER);
        button.setBackground(shape(bg,16));
        button.setMinimumHeight(dp(54));
        button.setPadding(dp(8),dp(10),dp(8),dp(10));
        if (image != null && host.getResources().getConfiguration().screenWidthDp >= 360) {
            button.addView(image, dp(22), dp(22));
        }
        TextView name = label(title,15,color);
        name.setPadding(image == null ? 0 : dp(6),0,0,0);
        name.setGravity(Gravity.CENTER);
        button.addView(name);
        actionable(button, title,16,action);
        return button;
    }

    private void confirm(String title, String message, String verb, int accent, Action action) {
        page(title, true);
        TextView warning = label(message,16,FG);
        warning.setPadding(dp(6),dp(4),dp(6),dp(10));
        add(warning,0);
        addButtons(button("取消", null, CARD, FG, this::mainPage),
                button("确认" + verb, null, accent, INK, () -> leave(action)), 16);
    }

    private TextView reading(LinearLayout card, String title) {
        if (card.getChildCount() > 0) divider(card, 18);
        boolean stacked = stackControls();
        LinearLayout item = stacked ? column() : row();
        item.setPadding(dp(18), dp(13), dp(18), dp(13));
        TextView key = label(title, 14, MUTED);
        TextView value = label("", 16, FG);
        if (stacked) {
            item.addView(key);
            value.setPadding(0, dp(4), 0, 0);
            item.addView(value);
        } else {
            key.setPadding(0, 0, dp(12), 0);
            item.addView(key);
            value.setGravity(Gravity.END);
            flex(item, value);
        }
        card.addView(item, MATCH_PARENT, WRAP_CONTENT);
        return value;
    }

    void showDisplayStatus(PanelView panel, Supplier<Display> currentDisplay) {
        page("显示连接状态", true);
        LinearLayout readings = card(0);
        TextView connection = reading(readings, "面板连接");
        TextView picture = reading(readings, "最近画面");
        TextView path = reading(readings, "画面路径");
        TextView requested = reading(readings, "来宾最高请求");
        TextView physical = reading(readings, "Android 显示模式");
        Action refresh = () -> {
            PanelView.PerformanceSnapshot state = panel.performanceSnapshot();
            boolean gpu = DisplayLink.onScreen(panel);
            long size = gpu ? DisplayLink.frameSize() : panel.bitmapFrameSize();
            connection.setText(state.connected ? "已连接" : "未连接");
            connection.setTextColor(state.connected ? MINT : PEACH);
            picture.setText(size == 0 ? "等待画面" : (size >>> 32) + " × " + (size & 0xffffffffL)
                    + " px" + (state.connected ? "" : "（缓存）"));
            path.setText(size == 0 ? "等待画面" : gpu ? "GPU 图层" : "面板传输");
            requested.setText(state.requestedHz > 0 ? state.requestedHz + " Hz" : "未报告");
            Display display = currentDisplay.get();
            Display.Mode mode = display == null ? null : display.getMode();
            physical.setText(mode == null ? "未知" : mode.getPhysicalWidth() + " × "
                    + mode.getPhysicalHeight() + " px · " + Math.round(mode.getRefreshRate()) + " Hz");
        };
        refresh.run();
        add(button("重新读取", null, GREEN_SURFACE, MINT, refresh), 12);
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
            Toast.makeText(a, "已保存，重启 macOS 后生效。", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(a, "无法写入 ikernel.args", Toast.LENGTH_LONG).show();
        }
    }

    private void performance() {
        page("性能与资源", true);
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        host.getSystemService(ActivityManager.class).getMemoryInfo(memory);
        memoryCard(memory);

        section("图形与显示");
        LinearLayout display = card(8);
        cycle(display, "刷新率上限", "自动跟随屏幕能力和系统限制", () -> {
            Gpu.RefreshMode current = Gpu.RefreshMode.current(host);
            return current.hz == 0 ? "自动" : current.hz + " Hz";
        }, () -> {
            Gpu.RefreshMode[] modes = Gpu.RefreshMode.values();
            modes[(Gpu.RefreshMode.current(host).ordinal() + 1) % modes.length].save(host);
        });
        divider(display, 18);
        List<Gpu.DriverMode> drivers = Gpu.driverModes(host);
        cycle(display, "GPU 驱动偏好", "启动时优先尝试所选驱动", () -> {
            Gpu.DriverMode current = Gpu.DriverMode.current(host);
            if (!drivers.contains(current)) return "自动";
            switch (current) {
                case AUTO: return "自动";
                case SYSTEM: return "系统驱动";
                default: return host.getString(current.label);
            }
        }, () -> {
            int selected = drivers.indexOf(Gpu.DriverMode.current(host));
            drivers.get((selected + 1) % drivers.size()).save(host);
        });
        divider(display, 18);
        toggle(display, "性能浮层", null, () -> PerformanceOverlay.enabled(host),
                on -> PerformanceOverlay.setEnabled(host, on));

        section("桌面调度");
        LinearLayout cpu = card(8);
        File args = argsFile(host);
        toggle(cpu, "性能核心优先", "优先调度窗口服务和访达",
                () -> hasLine(args, "--p-cores"), on -> setArg(host, "--p-cores", PERF_P_CORES, on));
        divider(cpu, 18);
        toggle(cpu, "自适应帧调度", "根据画面呈现时序调整提交时间（实验）",
                () -> hasLine(args, "--adaptive-phase"), on -> setArg(host, "--adaptive-phase", null, on));
        TextView note = label("刷新率、GPU 驱动和调度更改将在重启 macOS 后生效。",13,MUTED);
        note.setPadding(dp(4),0,dp(4),0);
        add(note,14);
    }

    private void section(String title) {
        TextView section = label(title,14,MUTED);
        section.setPadding(dp(4),0,0,0);
        add(section,18);
    }

    private void memoryCard(ActivityManager.MemoryInfo memory) {
        LinearLayout card = card(0);
        int pad = dp(18);
        card.setPadding(pad,pad,pad,pad);
        LinearLayout title = row();
        flex(title,label("可用内存",16,FG));
        title.addView(label("共 " + size(memory.totalMem),14,MUTED));
        card.addView(title);
        TextView available = label(size(memory.availMem),28, memory.lowMemory ? PEACH : MINT);
        available.setPadding(0,dp(6),0,dp(10));
        card.addView(available);
        View meter = new View(getContext()) {
            private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                float h = getHeight();
                float scale = getWidth() / (float) memory.totalMem;
                pen.setColor(0xff2b424c);
                canvas.drawRoundRect(0,0,getWidth(),h,h/2,h/2,pen);
                pen.setColor(memory.lowMemory ? PEACH : MINT);
                canvas.drawRoundRect(0,0,memory.availMem * scale,h,h/2,h/2,pen);
                pen.setColor(PEACH);
                float marker = memory.threshold * scale;
                canvas.drawRect(marker - dp(1),0,marker + dp(1),h,pen);
            }
        };
        card.addView(meter, MATCH_PARENT, dp(8));
        TextView limit = label("低内存阈值 " + size(memory.threshold),13,PEACH);
        limit.setPadding(0,dp(10),0,dp(5));
        card.addView(limit);
        card.addView(label("内存与显存由 Android 动态分配，macOS 按需共享可用内存。",13,MUTED));
    }

    private LinearLayout controlRow(LinearLayout card, String title, String detail) {
        LinearLayout item = row();
        item.setMinimumHeight(dp(58));
        item.setPadding(dp(18),dp(12),dp(18),dp(12));
        LinearLayout words = column();
        words.setPadding(0,0,dp(10),0);
        words.addView(label(title,16,FG));
        if (detail != null) {
            TextView caption = label(detail,13,MUTED);
            caption.setPadding(0,dp(4),0,0);
            words.addView(caption);
        }
        flex(item,words);
        card.addView(item, MATCH_PARENT, WRAP_CONTENT);
        return item;
    }

    private void cycle(LinearLayout card, String title, String detail,
                       Supplier<String> current, Action next) {
        LinearLayout item = controlRow(card,title,detail);
        TextView value = label(current.get(),14,MINT);
        value.setBackground(shape(GREEN_SURFACE,12));
        value.setPadding(dp(12),dp(8),dp(12),dp(8));
        value.setGravity(Gravity.CENTER);
        value.setMaxWidth(dp(128));
        Path arrows = new Path();
        arrows.moveTo(4,8); arrows.lineTo(20,8); arrows.lineTo(16,4);
        arrows.moveTo(20,16); arrows.lineTo(4,16); arrows.lineTo(8,20);
        ShapeDrawable glyph = stroke(arrows,MINT);
        glyph.setBounds(0,0,dp(17),dp(17));
        value.setCompoundDrawables(null,null,glyph,null);
        value.setCompoundDrawablePadding(dp(6));
        item.addView(value);
        actionable(item, "切换" + title + "，当前" + value.getText(), 0, () -> {
            next.run();
            value.setText(current.get());
            item.setContentDescription("切换" + title + "，当前" + value.getText());
            Toast.makeText(host,title + "已保存，重启 macOS 后生效。", Toast.LENGTH_SHORT).show();
        });
    }

    private void toggle(LinearLayout card, String title, String detail,
                        BooleanSupplier current, Consumer<Boolean> save) {
        LinearLayout item = controlRow(card,title,detail);
        Switch control = new Switch(getContext());
        int[][] states = {{android.R.attr.state_checked}, {}};
        control.setThumbTintList(new ColorStateList(states,new int[]{MINT,MUTED}));
        control.setTrackTintList(new ColorStateList(states,new int[]{0xff337966,0xff38505a}));
        control.setChecked(current.getAsBoolean());
        control.setFocusable(false);
        control.setClickable(false);
        control.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(control);
        String description = detail == null ? title : title + "，" + detail;
        actionable(item, description, 0, () -> {
            save.accept(!control.isChecked());
            control.setChecked(current.getAsBoolean());
        });
        item.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view,info);
                info.setClassName(Switch.class.getName());
                info.setCheckable(true);
                info.setChecked(control.isChecked());
            }
        });
    }
}
