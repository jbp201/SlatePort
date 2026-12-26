// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.animation.*;
import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;

/** Local workstation launcher, with no host account or credential handling. */
public final class SlateActivity extends Activity {
    static final int BG=0xff0b151c, CARD=0xff14242d, FG=0xfff1f7f7, MUTED=0xffa4b8c0,
        MINT=0xff8ae1c4, PEACH=0xffffbf94, INK=0xff0a302c;
    private SharedPreferences prefs;
    private MacDisplayProfile.Store displayStore;
    private TextView freeText, storage, projection, state, detail, primary, profile;
    private LinearLayout body, hardware, scaleGuide, actions;
    private View dockDivider;
    private TextView scaleAdvice, displayHint, activeDisplay;
    private RadioButton adaptiveDisplay, highResolutionDisplay;
    private SeekBar budget;
    private CheckBox auto;
    private boolean wide, spacious, stack, installed;
    private String runningPanel;
    private int resumeId;
    private Dialog infoPanel;
    private TabletInput input;
    private long used = -1, free, received, peak;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean measuring;

    private int dp(float x) { return Math.round(x * getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable bg=new GradientDrawable();
        bg.setCornerRadius(dp(radius)); bg.setColor(color); return bg;
    }
    private LinearLayout group(boolean row) {
        LinearLayout l=new LinearLayout(this); l.setOrientation(row?0:1);
        l.setBaselineAligned(false);
        if(row) l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }
    private TextView label(String value, int sp, int color, boolean bold) {
        return styleLabel(new TextView(this), value, sp, color, bold);
    }
    private <T extends TextView> T styleLabel(T t, String value, int sp, int color, boolean bold) {
        t.setText(value); t.setTextSize(sp); t.setTextColor(color); t.setIncludeFontPadding(false);
        t.setLineSpacing(dp(2),1f); t.setGravity(Gravity.CENTER_VERTICAL);
        t.setTypeface(Typeface.create("sans-serif"+(bold?"-medium":""),Typeface.NORMAL));
        return t;
    }
    private TextView action(String title,int color,View.OnClickListener tap) {
        Button t=styleLabel(new Button(this, null, 0), title, spacious?16:14, color, true);
        t.setAllCaps(false);
        t.setStateListAnimator(null);
        t.setMinWidth(dp(48)); t.setMinHeight(dp(48)); t.setGravity(Gravity.CENTER);
        t.setPadding(dp(spacious?16:10),dp(9),dp(spacious?16:10),dp(9));
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x387adaba),shape(0x158ae1c4,13),null));
        t.setOnClickListener(tap); t.setFocusable(true); return t;
    }
    private Drawable icon(int resource, int color, int size) {
        Drawable image = getDrawable(resource).mutate();
        image.setTint(color);
        image.setBounds(0, 0, dp(size), dp(size));
        return image;
    }
    private TextView tool(String title, int resource, View.OnClickListener tap) {
        TextView button = action(title, FG, tap);
        if (stack) return button;
        button.setCompoundDrawablesRelative(icon(resource, MINT, 22), null, null, null);
        button.setCompoundDrawablePadding(dp(8));
        return button;
    }
    private void buttons(LinearLayout row, boolean inline, TextView... items) {
        boolean column = row.getOrientation() == LinearLayout.VERTICAL;
        for (TextView item : items) {
            if (column) add(row, item, row.getChildCount() == 0 ? 0 : 8);
            else {
                LinearLayout.LayoutParams params = inline ? new LinearLayout.LayoutParams(-2, -2)
                        : new LinearLayout.LayoutParams(0, -2, 1);
                if (row.getChildCount() != 0) params.setMarginStart(dp(10));
                row.addView(item, params);
            }
        }
    }
    private void add(LinearLayout parent, View v, int top) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2); p.topMargin=dp(top);
        parent.addView(v,p);
    }
    private void flex(LinearLayout row,View v) { row.addView(v,new LinearLayout.LayoutParams(0,-2,1)); }
    private View divider(LinearLayout parent) {
        View rule = new View(this);
        rule.setBackgroundColor(0x20a4b8c0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(1));
        params.setMargins(0, dp(16), 0, dp(10));
        parent.addView(rule, params);
        return rule;
    }

    private void addScaleGuide(LinearLayout parent) {
        scaleGuide = group(false);
        scaleGuide.setBackground(shape(0x128ae1c4, 14));
        scaleGuide.setPadding(dp(14), dp(12), dp(14), dp(12));
        add(scaleGuide, label("HiDPI  ·  macOS 系统设置 → 显示器", 14, MINT, true), 0);
        scaleAdvice = label("", 14, FG, false);
        add(scaleGuide, scaleAdvice, 6);
        add(scaleGuide, label("4K 下更大字号可选 1500×1000 或 1350×900。", 13, MUTED, false), 4);
        add(parent, scaleGuide, 12);
    }

    private void updateScaleGuide(int selectedWidth, boolean native4K) {
        boolean showGuide = selectedWidth >= 3200;
        scaleGuide.setVisibility(showGuide ? View.VISIBLE : View.GONE);
        if (!showGuide) return;

        scaleAdvice.setText(native4K
                ? "选 1920×1280（默认），界面放大 2×，画面依然清晰。"
                : "界面偏小？先选「默认」。原生 4K 下的 1920×1280 对应 2× 高清缩放。");
    }
    private void sheet(String title, String body) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton("知道了",null).show();
    }
    private RadioButton displayOption(String title, boolean checked) {
        RadioButton option = styleLabel(new RadioButton(this), title, spacious ? 16 : 14, FG, true);
        option.setMinHeight(dp(48));
        option.setMinWidth(dp(48));
        option.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
        int[][] states = {{android.R.attr.state_checked}, {}};
        ColorStateList tint = new ColorStateList(states, new int[]{MINT, MUTED});
        option.setButtonTintList(tint);
        option.setTextColor(new ColorStateList(states, new int[]{MINT, FG}));
        GradientDrawable fill = shape(CARD, 12);
        fill.setColor(new ColorStateList(states, new int[]{0xff21483f, 0xff1b313a}));
        option.setBackground(new RippleDrawable(ColorStateList.valueOf(0x428ae1c4), fill, null));
        option.setChecked(checked);
        return option;
    }

    private void showResolutions() {
        int[] dm = Device.macLocalDisplayMetrics(this);
        int chosen = savedWidth();
        LinearLayout content = group(false);
        Dialog dialog = panel("桌面分辨率", panelWidth(552), content);
        add(content, label("点选即保存本机屏幕的分辨率。运行中的桌面会保留当前画面。",
                15, MUTED, false), 0);
        RadioGroup choices = new RadioGroup(this);
        choices.setOrientation(LinearLayout.VERTICAL);
        add(content, choices, 14);
        addResolution(choices, "自适应 · 最高 1920 px", 0, chosen, dialog);
        for (int width : Plan.WIDTHS) {
            int[] geometry = MacDesktop.resolveLocalGeometry(width, dm[0], dm[1], dm[2]);
            String title = displayMode(width, geometry);
            if (geometry[0] != width) title += " · 本机 " + pixelSize(geometry);
            addResolution(choices, title, width, chosen, dialog);
        }
        add(content, action("保存当前档为自定义", MINT, v -> saveCustomDisplay(dialog)), 14);
        TextView restore = action("恢复自定义档", FG, v -> restoreCustomDisplay(dialog));
        boolean hasCustom = MacDisplayProfile.customCap(displayStore) != null;
        restore.setEnabled(hasCustom);
        if (!hasCustom) restore.setAlpha(.45f);
        add(content, restore, 8);
        dialog.show();
    }

    private void addResolution(RadioGroup choices, String title, int width, int chosen, Dialog dialog) {
        RadioButton row = displayOption(title, false);
        row.setId(View.generateViewId());
        row.setOnClickListener(v -> {
            selectResolution(width);
            dialog.dismiss();
        });
        RadioGroup.LayoutParams params = new RadioGroup.LayoutParams(-1, -2);
        if (choices.getChildCount() > 0) params.topMargin = dp(6);
        choices.addView(row, params);
        if (width == chosen) choices.check(row.getId());
    }

    private void selectResolution(int width) {
        MacDisplayProfile.saveSelection(displayStore,
                MacDisplayProfile.capForWidth(width), true);
        refreshPlan();
    }

    private static boolean native4K(int[] geometry) {
        return geometry[0] == Plan.NATIVE_WIDTH && geometry[1] == 2560;
    }

    private static String pixelSize(int[] geometry) {
        return geometry[0] + " × " + geometry[1] + " px";
    }

    private static String displayMode(int width, int[] geometry) {
        if (width == 0) return "自适应";
        if (native4K(geometry)) return "原生 4K · " + pixelSize(geometry);
        return geometry[0] == width ? pixelSize(geometry) : width + " px 上限";
    }
    private String displayName(String capName) {
        Device.MacResolutionCap cap = Device.MacResolutionCap.valueOf(capName);
        int[] dm = Device.macLocalDisplayMetrics(this);
        int[] geometry = MacDesktop.resolveLocalGeometry(cap.effectiveMaxWidth(this), dm[0], dm[1], dm[2]);
        String size = pixelSize(geometry);
        if (cap == Device.MacResolutionCap.AUTO) return "自适应 · " + size;
        return cap.maxWidth == Plan.NATIVE_WIDTH ? "原生 4K · " + size : size;
    }
    private int savedWidth() {
        return Device.MacResolutionCap.current(this).maxWidth;
    }
    private int widthLimit() {
        return Device.MacResolutionCap.current(this).effectiveMaxWidth(this);
    }
    private void saveCustomDisplay(Dialog picker) {
        String cap = Device.MacResolutionCap.current(this).name();
        new AlertDialog.Builder(this).setTitle("保存自定义显示配置")
            .setMessage("将「" + displayName(cap) + "」保存为自定义显示配置。")
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", (d, w) -> {
                MacDisplayProfile.saveCustom(displayStore, cap, true);
                picker.dismiss();
                Toast.makeText(this, "已保存当前系统的自定义显示配置", Toast.LENGTH_SHORT).show();
            }).show();
    }
    private void restoreCustomDisplay(Dialog picker) {
        String cap = MacDisplayProfile.customCap(displayStore);
        if (cap == null) return;
        new AlertDialog.Builder(this).setTitle("恢复自定义显示配置")
            .setMessage("恢复已保存的「" + displayName(cap)
                    + "」？\n\n新值在下次启动生效；正在运行时不会自动重启。")
            .setNegativeButton("取消", null)
            .setPositiveButton("恢复", (d, w) -> {
                if (!MacDisplayProfile.restoreCustom(displayStore, true)) return;
                refreshPlan();
                picker.dismiss();
            }).show();
    }
    private int panelWidth(int limit) {
        int screen = getResources().getConfiguration().screenWidthDp;
        return Math.min(limit, screen - (screen >= 360 ? 32 : 16));
    }

    private Dialog panel(String title, int width, LinearLayout content) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Material_Dialog_NoActionBar);
        dialog.setTitle("SlatePort " + title);
        dialog.setCanceledOnTouchOutside(true);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(shape(BG, 24));
        window.setDimAmount(0.56f);
        if (!ValueAnimator.areAnimatorsEnabled()) window.setWindowAnimations(0);
        dialog.setContentView(panelLayout(title, content, v -> dialog.dismiss()));
        window.setLayout(dp(width), ViewGroup.LayoutParams.WRAP_CONTENT);
        infoPanel = dialog;
        dialog.setOnDismissListener(d -> { if (infoPanel == dialog) infoPanel = null; });
        return dialog;
    }

    private LinearLayout panelLayout(String title, LinearLayout content, View.OnClickListener close) {
        LinearLayout sheet = group(false);
        int inset = dp(wide ? 24 : 16);
        sheet.setPadding(inset, dp(12), inset, dp(12));
        LinearLayout header = group(true);
        TextView heading = label(title, 21, FG, true);
        heading.setAccessibilityHeading(true);
        flex(header, heading);
        header.addView(new Space(this), dp(12), 1);
        header.addView(action("关闭", MINT, close));
        add(sheet, header, 0);

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, dp(4));
        scroll.addView(content, -1, -2);
        // WRAP_CONTENT uses only the height left after measuring the header.
        add(sheet, scroll, 12);
        return sheet;
    }

    private void help() {
        LinearLayout content = group(false);
        add(content, label("本地登录", 16, FG, true), 0);
        add(content, label("用 darwin 登录 macOS，初始密码同名。首次登录后请修改密码。", 14, MUTED, false), 6);

        LinearLayout account = group(false);
        account.setBackground(shape(CARD, 18));
        account.setPadding(dp(16), dp(16), dp(16), dp(14));
        add(account, label("Apple 账户（实验）", 16, MINT, true), 0);
        add(account, label("在 macOS 打开「系统设置 → 登录 Apple 账户」，也可点 App Store 左下角的「登录」。", 14, FG, false), 8);
        add(account, label("原生 4K 下界面偏小？在「系统设置 → 显示器」选 1920×1280（默认）。", 13, MUTED, false), 6);
        divider(account);
        add(account, label("原系统实测可打开 Apple 账户登录页和 App Store 首页。", 14, FG, false), 0);
        add(account, label("真实账户登录、iCloud 同步、购买及下载安装仍待验证。请自行决定是否输入重要凭据。", 13, PEACH, false), 6);
        add(account, action("查看验证记录与限制  ↗", MINT,
                v -> web("https://github.com/jbp201/SlatePort/blob/main/docs/NOTES.md")), 10);
        add(content, account, 16);

        add(content, label("本地环境与存储", 16, FG, true), 18);
        add(content, label("基于 iDroid 0.12.0 构建，macOS 在应用目录内运行。首次安装默认使用简体中文。", 14, MUTED, false), 6);
        add(content, label("空间预算用于安装和部分导入检查，实际占用可超出预算。卸载会删除本地环境，请先备份文件。", 14, MUTED, false), 6);
        LinearLayout links = group(true);
        flex(links, action("项目主页  ↗", MINT, v -> web("https://github.com/jbp201/SlatePort")));
        links.addView(new View(this), dp(8), 1);
        flex(links, action("iCloud 网页版  ↗", MINT, v -> web("https://www.icloud.com/")));
        add(content, links, 14);
        panel("使用说明", panelWidth(528), content).show();
    }
    private void web(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))); }
        catch (ActivityNotFoundException e) {sheet("找不到浏览器", url);}
    }
    private LinearLayout header(float width) {
        LinearLayout bar = group(true);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher_foreground);
        int side = dp(spacious ? 62 : 50);
        bar.addView(logo, side, side);
        flex(bar, label("SlatePort", spacious ? 26 : 22, FG, true));

        boolean inline = width >= 620;
        LinearLayout navigation = group(width >= 290);
        buttons(navigation, inline, tool("使用说明", R.drawable.ic_ui_home_about, v -> help()),
                tool("控制台", R.drawable.ic_ui_home_apps, v -> SlateConsole.show(this)),
                tool("设置", R.drawable.ic_ui_home_controls, v -> startActivity(new Intent(this, SettingsActivity.class))));
        if (inline) {
            bar.addView(navigation, -2, -2);
            return bar;
        }
        LinearLayout header = group(false);
        add(header, bar, 0);
        add(header, navigation, 8);
        return header;
    }

    private FrameLayout coastFrame(int inset) {
        CoastView coast = new CoastView(this);
        FrameLayout landscape = new FrameLayout(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                super.onMeasure(widthSpec, heightSpec);
                // The caption determines the intrinsic height. Size the drawing to the
                // final frame even when its only MATCH_PARENT child was measured at zero.
                coast.measure(MeasureSpec.makeMeasureSpec(getMeasuredWidth(), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(getMeasuredHeight(), MeasureSpec.EXACTLY));
            }
        };
        landscape.setMinimumHeight(dp(wide ? 300 : 228));
        landscape.addView(coast, -1, -1);
        LinearLayout title = group(false);
        title.setPadding(inset, inset, inset, dp(wide ? 72 : 44));
        title.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x30091e29, 0x85091e29, 0x99091e29, 0x00091e29}));
        add(title, label("macOS " + Device.MAC.version, spacious ? 46 : wide ? 36 : 30, FG, true), 0);
        add(title, label("MacBook Air  ·  " + Device.MAC.build + "  /  原系统",
                spacious ? 17 : 14, 0xffd1e1e3, false), 8);
        FrameLayout.LayoutParams caption = new FrameLayout.LayoutParams(-1, -2);
        caption.bottomMargin = dp(wide ? 110 : 56);
        landscape.addView(title, caption);
        return landscape;
    }

    private LinearLayout desktop() {
        LinearLayout hero = group(false);
        hero.setBackground(shape(CoastView.SHORE, 24));
        hero.setClipToOutline(true);
        int inset = dp(spacious ? 34 : 20);
        hero.addView(coastFrame(inset), new LinearLayout.LayoutParams(-1, -2, 1));

        LinearLayout dock = group(false);
        dock.setPadding(inset, dp(6), inset, dp(spacious ? 28 : 18));
        LinearLayout status = group(false);
        state = label("", spacious ? 22 : 18, MINT, true);
        state.setCompoundDrawablePadding(dp(5));
        add(status, state, 0);
        detail = label("", spacious ? 16 : 14, 0xffc1d3da, false);
        add(status, detail, 6);
        primary = action("", INK, v -> startMac());
        primary.setTextSize(spacious ? 19 : 16);
        primary.setMinHeight(dp(spacious ? 62 : 54));
        primary.setMinWidth(dp(spacious ? 206 : 164));
        primary.setCompoundDrawablesRelative(null, null, icon(R.drawable.ic_ui_chevron, INK, 24), null);
        primary.setCompoundDrawablePadding(dp(8));
        primary.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40000000), shape(MINT, 16), null));
        if (ValueAnimator.areAnimatorsEnabled()) {
            StateListAnimator press = new StateListAnimator();
            press.addState(new int[]{android.R.attr.state_pressed}, scale(0.97f, 85));
            press.addState(new int[0], scale(1f, 150));
            primary.setStateListAnimator(press);
        }
        if (spacious) {
            LinearLayout launch = group(true);
            flex(launch, status);
            launch.addView(new Space(this), dp(16), 1);
            launch.addView(primary);
            add(dock, launch, 0);
        } else {
            add(dock, status, 0);
            add(dock, primary, 14);
        }
        dockDivider = divider(dock);
        auto = new CheckBox(this);
        auto.setText("通过向导后自动下载并启动");
        auto.setTextSize(spacious ? 16 : 14);
        auto.setMinHeight(dp(48));
        auto.setTextColor(FG);
        auto.setButtonTintList(ColorStateList.valueOf(MINT));
        auto.setChecked(prefs.getBoolean("auto", true));
        auto.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean("auto", on).apply());
        add(dock, auto, 0);
        actions = group(!stack);
        buttons(actions, wide, tool("Mac 下载目录", R.drawable.ic_ui_home_update, v -> MacApps.downloads(this)),
                tool("导入 DMG", R.drawable.ic_ui_home_apps, v -> MacApps.choose(this)));
        add(dock, actions, 4);
        add(hero, dock, 0);
        return hero;
    }

    private LinearLayout section(LinearLayout options, String title, int resource, TextView value) {
        LinearLayout card = group(false);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(shape(CARD, 22));
        int x = dp(spacious ? 28 : 18), y = dp(spacious ? 20 : 14);
        card.setPadding(x, y, x, y);
        TextView heading = label(title, spacious ? 20 : 18, FG, true);
        heading.setCompoundDrawablesRelative(icon(resource, MINT, 25), null, null, null);
        heading.setCompoundDrawablePadding(dp(10));
        heading.setAccessibilityHeading(true);
        if (value == null) {
            add(card, heading, 0);
        } else if (stack) {
            add(card, heading, 0);
            add(card, value, 10);
        } else {
            LinearLayout row = group(true);
            flex(row, heading);
            row.addView(value);
            add(card, row, 0);
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2, wide ? 1 : 0);
        if (options.getChildCount() > 0) params.topMargin = dp(spacious ? 18 : 12);
        options.addView(card, params);
        return card;
    }

    private TextView step(int delta) {
        TextView button = action(delta < 0 ? "−" : "+", MINT, v -> budget.incrementProgressBy(delta));
        button.setContentDescription((delta < 0 ? "减少" : "增加") + Plan.STEP + " GiB 预算");
        button.setTextSize(21);
        button.setPadding(dp(6), dp(6), dp(6), dp(6));
        return button;
    }

    private LinearLayout options() {
        LinearLayout options = group(false);
        int size = spacious ? 16 : 14;
        LinearLayout display = section(options, "桌面显示", R.drawable.ic_ui_home_desktop, null);
        display.setGravity(Gravity.TOP);
        add(display, label("本机屏幕 · 下次启动预估", size, MUTED, true), 12);
        profile = label("", spacious ? 26 : 22, FG, true);
        profile.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(display, profile, 4);
        displayHint = label("", size, MUTED, false);
        add(display, displayHint, 4);
        activeDisplay = label("", size, MUTED, false);
        add(display, activeDisplay, 8);

        adaptiveDisplay = displayOption("自适应", false);
        adaptiveDisplay.setOnClickListener(v -> selectResolution(0));
        int[] dm = Device.macLocalDisplayMetrics(this);
        int[] largest = MacDesktop.resolveLocalGeometry(Plan.NATIVE_WIDTH, dm[0], dm[1], dm[2]);
        highResolutionDisplay = displayOption(native4K(largest) ? "原生 4K" : "3840 px", false);
        highResolutionDisplay.setOnClickListener(v -> selectResolution(Plan.NATIVE_WIDTH));
        LinearLayout presets = group(!stack);
        buttons(presets, false, adaptiveDisplay, highResolutionDisplay);
        add(display, presets, 12);
        TextView resolutions = action("全部分辨率", MINT, v -> showResolutions());
        resolutions.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        resolutions.setCompoundDrawablesRelative(null, null, icon(R.drawable.ic_ui_chevron, MINT, 20), null);
        resolutions.setCompoundDrawablePadding(dp(8));
        add(display, resolutions, 6);
        addScaleGuide(display);

        storage = label("", spacious ? 26 : 22, MINT, true);
        LinearLayout space = section(options, "空间预算", R.drawable.ic_ui_home_hardware, storage);
        budget = new SeekBar(this);
        budget.setContentDescription("空间预算，每格 " + Plan.STEP + " GiB");
        budget.setMax((Plan.MAX - Plan.MIN) / Plan.STEP);
        budget.setProgress((SpaceGuard.budget(this) - Plan.MIN) / Plan.STEP);
        budget.setProgressTintList(ColorStateList.valueOf(MINT));
        budget.setProgressBackgroundTintList(ColorStateList.valueOf(0xff607f89));
        budget.setThumbTintList(ColorStateList.valueOf(MINT));
        budget.setMinimumHeight(dp(48));
        LinearLayout slider = group(true);
        slider.addView(step(-1));
        flex(slider, budget);
        slider.addView(step(1));
        add(space, slider, spacious ? 14 : 8);
        budget.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
            public void onProgressChanged(SeekBar b,int p,boolean fromUser) {
                prefs.edit().putInt("budget", Plan.MIN + p * Plan.STEP).apply();
                refreshBudget();
            }
        });
        freeText = label("", size, FG, false);
        add(space, freeText, 12);
        projection = label("", size, MUTED, false);
        add(space, projection, 7);

        return options;
    }

    private LinearLayout hardware() {
        LinearLayout panel = group(wide);
        panel.setBackground(shape(CARD, 20));
        int inset = dp(spacious ? 28 : 18);
        panel.setPadding(inset, dp(18), inset, dp(18));
        LinearLayout info = group(false);
        TextView summary = label("", spacious ? 18 : 15, FG, true);
        input = new TabletInput(this, summary);
        add(info, summary, 0);
        add(info, label(Build.MODEL + "   /   Android " + Build.VERSION.RELEASE + "   ·   "
                + SpaceGuard.size(Setup.totalMemory(this)) + " 内存", spacious ? 15 : 13, MUTED, false), 7);
        LinearLayout tools = group(!stack);
        buttons(tools, wide, tool("输入设备", R.drawable.ic_ui_home_device, v -> input.show()),
                tool("网络诊断", R.drawable.ic_ui_home_connection, v -> ConnectivityTest.open(this)));
        if (wide) {
            flex(panel, info);
            panel.addView(tools);
        } else {
            add(panel, info, 0);
            add(panel, tools, 14);
        }
        return panel;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = SpaceGuard.prefs(this);
        SharedPreferences panelPrefs = getSharedPreferences("panel", MODE_PRIVATE);
        displayStore = new MacDisplayProfile.Store() {
            public String getString(String key, String fallback) { return panelPrefs.getString(key, fallback); }
            public void putString(String key, String value) { panelPrefs.edit().putString(key, value).apply(); }
            public void putSelection(String key, String value, String migrationKey) {
                panelPrefs.edit().putString(key, value).putBoolean(migrationKey, true).apply();
            }
        };
        Configuration config = getResources().getConfiguration();
        float width = config.screenWidthDp / Math.max(1f, config.fontScale);
        wide = width >= 840;
        spacious = width >= 1160 && config.screenHeightDp >= 780;
        stack = width < 400;
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        ScrollView sc = new ScrollView(this);
        sc.setId(android.R.id.list); // ScrollView retains position across configuration changes.
        sc.setBackgroundColor(BG);
        sc.setFillViewport(true);
        sc.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in;
        });
        LinearLayout all = group(false);
        int pad = dp(spacious ? 44 : wide ? 24 : 16);
        all.setPadding(pad, dp(spacious ? 18 : 10), pad, dp(spacious ? 24 : 14));
        sc.addView(all);
        add(all, header(width), 0);
        body = group(wide);
        if (wide) {
            body.addView(desktop(), new LinearLayout.LayoutParams(0, -1, 1.24f));
            LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, -1, 1);
            right.leftMargin = dp(spacious ? 22 : 16);
            body.addView(options(), right);
        } else {
            add(body, desktop(), 0);
            add(body, options(), 14);
        }
        // fillViewport gives surplus height to the landscape and panels. Tall content still scrolls.
        LinearLayout.LayoutParams middle = new LinearLayout.LayoutParams(-1, -2, wide ? 1 : 0);
        middle.topMargin = dp(spacious ? 24 : 14);
        all.addView(body, middle);
        hardware = hardware();
        add(all, hardware, spacious ? 22 : 14);
        add(all, label("本地登录可用，Apple 账户和 App Store 兼容功能仍在实验中，验证范围有限。",
                spacious ? 15 : 13, MUTED, false), spacious ? 18 : 12);
        setContentView(sc);
        if (b == null) {
            enter(body, 12, 230);
            enter(hardware, 16, 270);
        }
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::leaveLauncher);
        }
        if (b==null) SlateUpdater.onLaunch(this);
    }
    @Override public void onBackPressed() { leaveLauncher(); }

    @Override protected void onDestroy() {
        if (infoPanel != null) infoPanel.dismiss();
        super.onDestroy();
    }

    private void leaveLauncher() {
        moveTaskToBack(true);
    }

    private ObjectAnimator scale(float to, int duration) {
        return ObjectAnimator.ofPropertyValuesHolder(primary,
                PropertyValuesHolder.ofFloat(View.SCALE_X, to),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, to)).setDuration(duration);
    }

    private void settle(View view) {
        view.animate().cancel();
        view.setAlpha(1);
        view.setTranslationY(0);
    }

    private void enter(View view, int offset, int duration) {
        settle(view);
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        view.setAlpha(.68f);
        view.setTranslationY(dp(offset));
        view.animate().translationY(0).alpha(1).setDuration(duration)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    @Override protected void onResume() {
        super.onResume();
        input.start();
        refresh();
        SlateUpdater.onResume(this);
    }
    @Override protected void onPause() {
        resumeId++;
        settle(body);
        settle(hardware);
        primary.setPressed(false);
        primary.jumpDrawablesToCurrentState();
        input.stop();
        SlateUpdater.onPause(this);
        super.onPause();
    }

    private void showStatus(String title, String message, String button, int color) {
        state.setText(title);
        state.setTextColor(color);
        state.setCompoundDrawablesRelative(icon(R.drawable.ic_ui_dot, color, 24), null, null, null);
        detail.setText(message);
        primary.setText(button);
    }

    private static String panelSize(String panel) {
        String[] parts = panel.split("@", 2);
        return parts[0].replace("x", " × ") + " px" + (parts.length > 1 ? "  ·  " + parts[1] + " ppi" : "");
    }

    private void showSession(String panel) {
        runningPanel = panel;
        String pixels = panel.isEmpty() ? "继续当前会话" : "当前桌面  " + panelSize(panel);
        showStatus("macOS 正在运行", pixels, "返回桌面", MINT);
        updateActiveDisplay();
    }

    private void refreshStatus(boolean downloading) {
        runningPanel = null;
        if (downloading) {
            showStatus("正在准备环境", "在向导中查看下载和安装进度", "查看准备进度", PEACH);
        } else if (!installed) {
            if (FirmwareDownload.downloaded(this)) {
                showStatus("组件已下载", "尚未安装，请在向导中继续。", "继续准备", PEACH);
            } else if (received > 0) {
                showStatus(downloadState(), "已下载 " + SpaceGuard.size(received) + " / "
                        + SpaceGuard.size(Device.MAC.downloadTotal()), "继续准备", PEACH);
            } else {
                showStatus("首次安装", "在线安装需下载约 " + SpaceGuard.size(Device.MAC.downloadTotal()),
                        "检查设备并安装", PEACH);
            }
        } else {
            String panel = Kernel.runningMacPanelSpec();
            if (panel != null) {
                showSession(panel);
                return;
            }
            showStatus("已安装 macOS", "本地登录账户  darwin", "启动 macOS", MINT);
            // A guest started by a previous app process is only visible through the panel socket.
            int id = resumeId;
            Context app = getApplicationContext();
            new Thread(() -> {
                String active = Kernel.probeRunningMacPanelSpec(app);
                // Setup.needed may invoke getprop. Keep that check off the UI thread too.
                boolean needsGuide = active == null && Setup.needed(app);
                if (active != null || needsGuide) ui.post(() -> {
                    if (id != resumeId) return;
                    if (needsGuide) {
                        showStatus("已安装 macOS", "启动前还需完成设置向导", "继续设置", PEACH);
                    } else {
                        showSession(active);
                    }
                });
            }, "slate-session").start();
        }
    }

    private void refresh() {
        boolean downloading = DownloadService.running();
        installed = !downloading && Device.MAC.installed(this);
        received=installed ? 0 : FirmwareDownload.have(this);
        peak=Plan.required(Device.MAC.storageNeeded,Device.MAC.downloadTotal(),received);
        boolean canAutomate = !installed && !downloading;
        dockDivider.setVisibility(installed || canAutomate ? View.VISIBLE : View.GONE);
        actions.setVisibility(installed ? View.VISIBLE : View.GONE);
        auto.setVisibility(canAutomate ? View.VISIBLE : View.GONE);
        refreshStatus(downloading);
        refreshPlan();
        if (!measuring) {
            measuring = true;
            refreshBudget();
            Context app = getApplicationContext();
            new Thread(() -> {
                long bytes = SpaceGuard.used(app);
                long remaining = SpaceGuard.free(app);
                ui.post(() -> {
                    measuring = false;
                    if (isDestroyed()) return;
                    used = bytes;
                    free = remaining;
                    refreshBudget();
                });
            }, "slate-storage").start();
        }
    }
    private void refreshBudget() {
        int limit = SpaceGuard.budget(this);
        storage.setText(limit+" GiB");
        if (measuring && used < 0) {
            freeText.setText("正在读取本机存储…");
            projection.setText("");
            return;
        }
        long room=Plan.remaining(free,used,limit);
        freeText.setText("平板可用 "+SpaceGuard.size(free)+"   ·   应用已用 "+SpaceGuard.size(used));
        boolean fits=installed || room>=peak;
        projection.setTextColor(fits&&room>0?MUTED:PEACH);
        projection.setText(used<0?"无法测量应用用量，暂停新下载。":installed?"预算内还可使用 "+SpaceGuard.size(room)+"，为安卓保留 8 GiB 余量。":
            fits?"安装还需 "+SpaceGuard.size(peak)+"，为安卓保留 8 GiB 余量。":"在线安装还差 "+SpaceGuard.size(Math.max(peak+Plan.RESERVE-free,peak+used-limit*Plan.GIB))+"，请检查预算和剩余空间。");
    }
    private void refreshPlan() {
        int selected = savedWidth();
        int[] dm = Device.macLocalDisplayMetrics(this);
        int[] geometry = MacDesktop.resolveLocalGeometry(widthLimit(), dm[0], dm[1], dm[2]);
        String effective;
        try { effective = Kernel.effectiveMacPanelSpec(this); }
        catch (RuntimeException unavailable) { effective = MacDesktop.panelSpec(geometry); }
        String[] parts = effective.split("@", 2);
        boolean isNative4K = "3840x2560".equals(parts[0]) || "2560x3840".equals(parts[0]);
        profile.setText(panelSize(effective));
        displayHint.setText(selected == 0 ? "自适应 · 随温度和电量调整"
                : isNative4K ? "原生 4K" : "固定 · " + selected + " px 上限");
        adaptiveDisplay.setChecked(selected == 0);
        highResolutionDisplay.setChecked(selected == Plan.NATIVE_WIDTH);
        updateActiveDisplay();
        int effectiveWidth;
        try { effectiveWidth = Integer.parseInt(parts[0].split("x", 2)[0]); }
        catch (RuntimeException ignored) { effectiveWidth = geometry[0]; }
        updateScaleGuide(effectiveWidth, isNative4K);
    }

    private void updateActiveDisplay() {
        activeDisplay.setVisibility(runningPanel != null ? View.VISIBLE : View.GONE);
        if (runningPanel == null) return;
        String pixels = runningPanel.isEmpty() ? "分辨率未知" : panelSize(runningPanel);
        activeDisplay.setText("当前桌面 · " + pixels + "\n改动在重启 macOS 后生效。");
    }

    private boolean macRunning() {
        return runningPanel != null;
    }

    private static String downloadState() {
        switch (FirmwareDownload.status.phase) {
            case PAUSED: return "下载已暂停";
            case FAILED: return "下载失败，进度已保留";
            default: return "已保留下载进度";
        }
    }

    private void startMac() {
        if (Device.current(this)!=Device.MAC) { sheet("设备选择异常","请在设置中选择 Mac 后重试。"); return; }
        if (Device.MAC.installed(this) || DownloadService.running()) { launch(false); return; }
        String download=SpaceGuard.size(Math.max(0,Device.MAC.downloadTotal()-received));
        new AlertDialog.Builder(this).setTitle("准备 macOS "+Device.MAC.version)
            .setMessage("向导会检查处理器、GPU、存储和后台运行条件。在线安装将从 Apple 下载约 "+download+
                "。自动下载仅在开始时检查非计费网络，切换网络可能产生流量费用。\n\n请确认你有权使用该软件。安装使用应用私有目录，无需刷机。"+
                "首次登录使用本地账户 darwin，初始密码同名。Apple 账户为实验功能，详情见「使用说明」。")
            .setNegativeButton("取消",null).setPositiveButton("进入向导",(d,i)->launch(auto.isChecked())).show();
    }
    private boolean checkingPanel;
    private void openMain(boolean setup, boolean automatic) {
        Intent i=new Intent(this,setup?SetupActivity.class:MainActivity.class);
        if (!setup) i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        if (automatic) i.putExtra(SlateFlow.AUTO,true).putExtra(SlateFlow.BOOT,true);
        startActivity(i);
    }
    private void launch(boolean automatic) {
        if (checkingPanel) return;
        if (DownloadService.running()) { openMain(true,automatic); return; }
        final Context app=getApplicationContext();
        int id = resumeId;
        checkingPanel=true;
        new Thread(()->{
            boolean setup = Setup.needed(app);
            String desired = setup ? null : Kernel.effectiveMacPanelSpec(app);
            String running = setup ? null : Kernel.probeRunningMacPanelSpec(app);
            ui.post(()->{
                checkingPanel=false;
                if (id != resumeId || isFinishing() || isDestroyed()) return;
                if (setup || !BootStats.macDesktopRestartNeeded(running, desired)) {
                    openMain(setup, automatic);
                    return;
                }
                showResolutionChange(running, desired, automatic, app);
            });
        },"probe-mac-resolution").start();
    }

    private void showResolutionChange(String running, String desired, boolean automatic, Context app) {
        LinearLayout content = group(false);
        Dialog dialog = panel("应用分辨率", panelWidth(552), content);
        add(content, label("当前桌面", 14, MUTED, true), 0);
        add(content, label(running.isEmpty() ? "分辨率未知" : panelSize(running), 18, FG, true), 4);
        add(content, label("下次启动", 14, MUTED, true), 14);
        add(content, label(panelSize(desired), 18, MINT, true), 4);
        add(content, label("立即重启前请保存工作。未保存的文档可能丢失。", 15, PEACH, false), 14);
        add(content, action("返回当前桌面 · 稍后生效", MINT, v -> {
            dialog.dismiss();
            openMain(false, automatic);
        }), 16);
        add(content, action("立即重启 macOS", PEACH, v -> {
            dialog.dismiss();
            restartMac(app);
        }), 8);
        dialog.show();
    }
    private void restartMac(Context app) {
        new Thread(()->{
            Kernel.restartMac(app);
            ui.post(()->{
                if (isFinishing() || isDestroyed()) return;
                startActivity(new Intent(this,MainActivity.class).setAction(MainActivity.ACTION_MAC_RESTARTED)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            });
        },"restart-mac").start();
    }
}
