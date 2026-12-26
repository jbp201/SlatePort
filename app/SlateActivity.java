// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;

/** Local workstation launcher, with no host account or credential handling. */
public final class SlateActivity extends Activity {
    static final int BG=0xff0b151c, CARD=0xff14242d, FG=0xfff1f7f7, MUTED=0xffa4b8c0,
        MINT=0xff8ae1c4, PEACH=0xffffbf94, INK=0xff0a302c;
    private SharedPreferences prefs;
    private TextView freeText, storage, projection, versionNote, state, controls, primary, profile;
    private LinearLayout scaleGuide;
    private TextView scaleAdvice;
    private SeekBar budget;
    private CheckBox auto;
    private boolean wide, installed, checking;
    private Catalog latest;
    private TabletInput input;
    private long used = -1, free, received, peak;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private int dp(float x) { return Math.round(x * getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable bg=new GradientDrawable();
        bg.setCornerRadius(dp(radius)); bg.setColor(color); return bg;
    }
    private LinearLayout group(boolean row) {
        LinearLayout l=new LinearLayout(this); l.setOrientation(row?0:1);
        if(row) l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }
    private TextView label(String value, int sp, int color, boolean bold) {
        TextView t=new TextView(this);
        t.setText(value); t.setTextSize(sp); t.setTextColor(color); t.setIncludeFontPadding(false);
        t.setLineSpacing(dp(2),1f); t.setGravity(Gravity.CENTER_VERTICAL);
        t.setTypeface(Typeface.create("sans-serif"+(bold?"-medium":""),Typeface.NORMAL));
        return t;
    }
    private TextView action(String title,int color,View.OnClickListener tap) {
        TextView t=label(title,14,color,true); t.setMinHeight(dp(44)); t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12),0,dp(12),0);
        t.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x227adaba),shape(0x0812aabb,12),null));
        t.setOnClickListener(tap); t.setFocusable(true); return t;
    }
    private void add(LinearLayout parent, View v, int top) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2); p.topMargin=dp(top);
        parent.addView(v,p);
    }
    private void flex(LinearLayout row,View v) { row.addView(v,new LinearLayout.LayoutParams(0,-2,1)); }
    private void divider(LinearLayout parent) {
        View rule = new View(this);
        rule.setBackgroundColor(0x20a4b8c0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(1));
        params.setMargins(0, dp(16), 0, dp(10));
        parent.addView(rule, params);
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
    private void controls() {
        int[] dm=Device.macLocalDisplayMetrics(this);
        int chosen=savedWidth();
        String[] modes=new String[Plan.WIDTHS.length+1];
        modes[0]="自适应   ·   最高 1920 px（按温度与电量）";
        int checked=0;
        for(int i=0;i<Plan.WIDTHS.length;i++){
            int width=Plan.WIDTHS[i];
            int[] g=MacDesktop.resolveLocalGeometry(width,dm[0],dm[1],dm[2]);
            modes[i+1]=(width==Plan.NATIVE_WIDTH?"原生 4K   ·   ":"")+g[0]+" × "+g[1];
            if(width==chosen) checked=i+1;
        }
        new AlertDialog.Builder(this).setTitle("桌面分辨率（macOS 画面）")
            .setSingleChoiceItems(modes,checked,(d,i)->{
                int width=i==0?0:Plan.WIDTHS[i-1];
                prefs.edit().putInt("resolution",width).remove("mode").apply();
                Device.MacResolutionCap.fromMaxWidth(width==0?adaptiveWidth():width).save(this);
                refreshPlan(); d.dismiss();
            }).setNegativeButton("取消",null).show();
    }
    private int savedWidth() {
        if (prefs.contains("resolution")) {
            int width=prefs.getInt("resolution",0);
            return Plan.indexOfWidth(width)>=0?width:0;
        }
        int old=prefs.getInt("mode",0);
        return old==1?1920:old==2?1600:old==3?1280:0;
    }
    private int adaptiveWidth() {
        PowerManager power=getSystemService(PowerManager.class);
        BatteryManager battery=getSystemService(BatteryManager.class);
        return Plan.resolution(1920,Build.VERSION.SDK_INT>=29?power.getCurrentThermalStatus():0,
            power.isPowerSaveMode(),battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),battery.isCharging());
    }
    private int widthLimit() {
        int width=savedWidth();
        return width>0?width:adaptiveWidth();
    }
    private String resolutionName() {
        int width=savedWidth();
        return width==0?"自适应":width==Plan.NATIVE_WIDTH?"原生 4K":width+" px";
    }

    private void help() {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Material_Dialog_NoActionBar);
        dialog.setTitle("SlatePort 使用说明");
        dialog.setCanceledOnTouchOutside(true);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(shape(BG, 24));
        window.setDimAmount(0.56f);

        LinearLayout sheet = group(false);
        int inset = dp(wide ? 24 : 16);
        sheet.setPadding(inset, dp(12), inset, dp(12));
        LinearLayout header = group(true);
        flex(header, label("使用说明", 21, FG, true));
        header.addView(action("关闭", MINT, v -> dialog.dismiss()));
        add(sheet, header, 0);

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = group(false);
        scroll.addView(content, -1, -2);
        add(sheet, scroll, 10);
        add(content, label("本地登录", 16, FG, true), 0);
        add(content, label("用 darwin 登录 macOS，初始密码同名。首次登录后请修改密码。", 14, MUTED, false), 6);

        LinearLayout account = group(false);
        account.setBackground(shape(CARD, 18));
        account.setPadding(dp(16), dp(16), dp(16), dp(14));
        add(account, label("Apple 账户（实验）", 16, MINT, true), 0);
        add(account, label("在 macOS 打开「系统设置 → 登录 Apple 账户」，也可点 App Store 左下角的「登录」。", 14, FG, false), 8);
        add(account, label("原生 4K 下界面偏小？在「系统设置 → 显示器」选 1920×1280（默认）。", 13, MUTED, false), 6);
        divider(account);
        add(account, label("实测可打开 Apple 账户登录页和 App Store 首页。", 14, FG, false), 0);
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
        dialog.setContentView(sheet);
        int width = dp(Math.min(528, getResources().getConfiguration().screenWidthDp - 32));
        window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        dialog.show();
    }
    private void web(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))); }
        catch (ActivityNotFoundException e) {sheet("找不到浏览器", url);}
    }
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs=SpaceGuard.prefs(this);
        wide=getResources().getConfiguration().screenWidthDp>=760;
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        ScrollView sc=new ScrollView(this); sc.setBackgroundColor(BG); sc.setFillViewport(true);
        sc.setOnApplyWindowInsetsListener((v,in)->{
            v.setPadding(in.getSystemWindowInsetLeft(),in.getSystemWindowInsetTop(),
                in.getSystemWindowInsetRight(),in.getSystemWindowInsetBottom()); return in;
        });
        LinearLayout all=group(false);
        int pad=dp(wide?30:18); all.setPadding(pad,dp(14),pad,dp(14)); sc.addView(all);
        LinearLayout bar=group(true);
        ImageView logo=new ImageView(this); logo.setImageResource(R.drawable.ic_launcher_foreground);
        bar.addView(logo,dp(50),dp(50)); flex(bar,label("SlatePort",22,FG,true));
        LinearLayout navigation=group(true);
        navigation.addView(action("使用说明",MUTED,v->help()));
        navigation.addView(action("控制台",MUTED,v->SlateConsole.show(this)));
        navigation.addView(action("设置",MINT,v->startActivity(new Intent(this,SettingsActivity.class))));
        add(all,bar,0);
        android.content.res.Configuration config = getResources().getConfiguration();
        if (config.screenWidthDp < 420 * config.fontScale) add(all,navigation,2);
        else bar.addView(navigation);
        LinearLayout body=group(wide); body.setGravity(Gravity.TOP);
        FrameLayout hero=new FrameLayout(this); hero.setBackground(shape(CARD,22)); hero.setClipToOutline(true);
        hero.addView(new CoastView(this),-1,-1);
        LinearLayout copy=group(false); int inset=dp(wide?26:20);
        copy.setPadding(inset,inset,inset,inset);
        state=label("",13,MINT,true);
        state.setBackground(shape(0xb30b151c, 10));
        state.setPadding(dp(10),dp(5),dp(10),dp(5));
        copy.addView(state, -2, -2);
        add(copy,label("macOS  "+Device.MAC.version,wide?36:30,FG,true),12);
        add(copy,label("MacBook Air  ·  "+Device.MAC.build+"  /  实验版",14,0xffd1e1e3,false),4);
        copy.addView(new View(this),new LinearLayout.LayoutParams(1,0,1));
        primary=action("",INK,v->startMac()); primary.setTextSize(16); primary.setMinHeight(dp(50));
        primary.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x40000000),shape(MINT,14),null));
        add(copy,primary,0);
        hero.addView(copy,-1,-1);
        LinearLayout options=group(false); options.setBackground(shape(CARD,22));
        int inner=dp(wide?22:18); options.setPadding(inner,inner,inner,inner);
        LinearLayout cap=group(true); flex(cap,label("空间预算",18,FG,true)); storage=label("",23,MINT,true);
        cap.addView(storage); add(options,cap,0);
        budget=new SeekBar(this); budget.setContentDescription("空间预算，每格 4 GiB");
        budget.setMax((Plan.MAX-Plan.MIN)/Plan.STEP); budget.setProgress((SpaceGuard.budget(this)-Plan.MIN)/Plan.STEP);
        budget.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
        budget.setThumbTintList(android.content.res.ColorStateList.valueOf(MINT));
        budget.setMinimumHeight(dp(44)); add(options,budget,2);
        budget.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
            public void onProgressChanged(SeekBar b,int p,boolean fromUser) {
                if(fromUser) { prefs.edit().putInt("budget",Plan.MIN+p*Plan.STEP).apply(); refreshPlan(); }
            }
        });
        freeText=label("",13,MUTED,false); add(options,freeText,1);
        projection=label("",13,MUTED,false); add(options,projection,6);
        divider(options);
        LinearLayout display=group(true); flex(display,label("桌面显示",18,FG,true));
        controls=action("",MINT,v->controls()); display.addView(controls); add(options,display,0);
        profile=label("",13,MUTED,false); add(options,profile,4);
        addScaleGuide(options);
        divider(options);
        LinearLayout versions=group(true); flex(versions,label("Apple 版本目录",18,FG,true));
        versions.addView(action("检查版本",MINT,v->checkVersion())); add(options,versions,0);
        versionNote=label("仅安装当前引擎支持的版本。",13,MUTED,false); add(options,versionNote,4);
        versionNote.setOnClickListener(v->{ if(latest!=null) showLatest(); else checkVersion(); });
        auto=new CheckBox(this); auto.setText("通过向导后自动下载并启动"); auto.setTextSize(14); auto.setMinHeight(dp(44));
        auto.setTextColor(FG); auto.setButtonTintList(android.content.res.ColorStateList.valueOf(MINT));
        auto.setChecked(prefs.getBoolean("auto",true));
        auto.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("auto",on).apply());
        add(options,auto,9);
        LinearLayout files=group(true);
        files.addView(action("Mac 下载目录",MINT,v->MacApps.downloads(this)));
        files.addView(action("导入 DMG",MINT,v->MacApps.choose(this)));
        add(options,files,10);
        actions=files;
        if(wide) {
            body.addView(hero,new LinearLayout.LayoutParams(0,-1,1.15f));
            body.addView(new View(this),dp(18),1); flex(body,options);
            options.setMinimumHeight(dp(380));
        } else {
            body.addView(hero,-1,dp(285)); add(body,options,14);
        }
        add(all,body,16);
        LinearLayout hardware=group(wide);
        hardware.setBackground(shape(CARD,18));
        hardware.setPadding(inner,dp(12),inner,dp(12));
        TextView summary=label("",14,FG,true);
        input=new TabletInput(this,summary);
        if(wide) flex(hardware,summary); else add(hardware,summary,4);
        LinearLayout tools=group(true);
        tools.addView(action("输入设备",MINT,v->input.show()));
        tools.addView(action("网络诊断",MINT,v->ConnectivityTest.open(this)));
        if(wide) hardware.addView(tools); else add(hardware,tools,5);
        add(all,hardware,16);
        add(all,label(Build.MODEL+"   /   Android "+Build.VERSION.RELEASE+"   ·   "+SpaceGuard.size(Setup.totalMemory(this))
                +" 内存   ·   "+(wide?"平板布局":"紧凑布局"),13,MUTED,false),18);
        add(all,label("本地登录可用，Apple 账户和 App Store 兼容功能仍在实验中，验证范围有限。",13,MUTED,false),7);
        setContentView(sc);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::leaveLauncher);
        }
        if (b==null && SlateFlow.unmetered(this)) checkVersion();
        if (b==null) SlateUpdater.onLaunch(this);
    }
    @Override public void onBackPressed() { leaveLauncher(); }

    private void leaveLauncher() {
        moveTaskToBack(true);
    }

    private View actions;
    @Override protected void onResume() {
        super.onResume();
        input.start();
        refresh();
        SlateUpdater.onResume(this);
    }
    @Override protected void onPause() {
        input.stop();
        super.onPause();
    }
    private void refresh() {
        installed=Device.MAC.installed(this) && !DownloadService.running();
        received=FirmwareDownload.have(this); free=SpaceGuard.free(this);
        peak=Plan.required(Device.MAC.storageNeeded,Device.MAC.downloadTotal(),received);
        used=SpaceGuard.used(this);
        actions.setVisibility(installed?View.VISIBLE:View.GONE);
        auto.setVisibility(installed?View.GONE:View.VISIBLE);
        state.setText(installed?"本机环境已就绪":DownloadService.running()?"正在准备环境":received>0?"已保留下载进度":"本地运行环境");
        primary.setText(installed?"启动 macOS    →":DownloadService.running()?"查看准备进度    →":received>0?"继续准备    →":"检查设备并安装    →");
        refreshPlan();
    }
    private void refreshPlan() {
        storage.setText(SpaceGuard.budget(this)+" GiB");
        long room=Plan.remaining(free,used,SpaceGuard.budget(this));
        freeText.setText("平板可用 "+SpaceGuard.size(free)+"   ·   应用已用 "+SpaceGuard.size(used));
        boolean fits=installed || room>=peak;
        projection.setTextColor(fits&&room>0?MUTED:PEACH);
        projection.setText(used<0?"无法测量应用用量，暂停新下载。":installed?"预算内还可使用 "+SpaceGuard.size(room)+"，为安卓保留 8 GiB 余量。":
            fits?"安装还需 "+SpaceGuard.size(peak)+"，为安卓保留 8 GiB 余量。":"在线安装还差 "+SpaceGuard.size(Math.max(peak+Plan.RESERVE-free,peak+used-SpaceGuard.budget(this)*Plan.GIB))+"，请检查预算和剩余空间。");
        int width=widthLimit();
        int[] dm=Device.macLocalDisplayMetrics(this);
        int[] geom=MacDesktop.resolveLocalGeometry(width,dm[0],dm[1],dm[2]);
        controls.setText(resolutionName()+"   ›");
        int selected = savedWidth();
        boolean native4K = geom[0] == Plan.NATIVE_WIDTH && geom[1] == 2560;
        String pixels = native4K ? "原生像素" : "桌面像素";
        profile.setText(pixels+"  "+geom[0]+" × "+geom[1]+" px"+
                (selected==0 ? "  ·  随温度和电量调整" : "")+
                (installed ? "，更改后重启 macOS 生效。" : "，下次启动生效。"));
        updateScaleGuide(selected, native4K);
    }
    private void checkVersion() {
        if (checking) return;
        checking=true; versionNote.setTextColor(MUTED);
        versionNote.setText("正在查询 Apple 的公开版本目录…");
        new Thread(()->{
            Catalog entry=null;
            try { entry=Catalog.check(Device.MAC.model); } catch (Exception unavailable) { /* offline */ }
            final Catalog found=entry;
            ui.post(()->{
                checking=false; if(isDestroyed())return;
                latest=found;
                versionNote.setText(found==null ? "暂时无法查询。安装仍使用兼容版本。" :
                    "官方 "+found.version+"  ·  "+(found.matches(Device.MAC.version,Device.MAC.build) ?
                    "已适配" : "尚未适配")+"  ·  查看镜像  ↗");
                versionNote.setTextColor(found==null?MUTED:MINT);
            });
        },"apple-public-catalog").start();
    }
    private void showLatest() {
        final Catalog item=latest;
        String filename=Uri.parse(item.address).getLastPathSegment();
        new AlertDialog.Builder(this).setTitle("Apple 官方恢复镜像")
            .setMessage("macOS "+item.version+"  ·  "+item.build+"\nupdates.cdn-apple.com\n\n"+
                "完整 IPSW 通常超过 20 GB。下载到安卓的公共下载目录，占用额外空间，不计入应用预算。"+
                "应用只会启动已适配的 "+Device.MAC.version+" ("+Device.MAC.build+")。此操作仅保存文件，不会安装或升级。")
            .setNegativeButton("取消",null).setPositiveButton("仅用 Wi-Fi 下载",(d,i)->{
                if (Build.VERSION.SDK_INT<29) {web(item.address);return;}
                if (SpaceGuard.free(this)<Plan.RESERVE+30*Plan.GIB) {
                    sheet("可用空间不足","请为整包预留至少 30 GiB，另给安卓留出 8 GiB。");return;
                }
                try {
                    DownloadManager.Request request = new DownloadManager.Request(Uri.parse(item.address))
                        .setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI)
                        .setAllowedOverMetered(false).setAllowedOverRoaming(false)
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setTitle(filename).setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,filename);
                    getSystemService(DownloadManager.class).enqueue(request);
                    Toast.makeText(this,"已交给安卓下载管理器",Toast.LENGTH_LONG).show();
                } catch (RuntimeException ex) {sheet("无法创建下载","请确认系统下载管理器可用。");}
            }).show();
    }
    private void startMac() {
        refresh();
        if (Device.current(this)!=Device.MAC) { sheet("设备选择异常","请在设置中选择 Mac 后重试。"); return; }
        if (installed || DownloadService.running()) { launch(false); return; }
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
        Device.MacResolutionCap.fromMaxWidth(widthLimit()).save(this);
        boolean setup=DownloadService.running() || Setup.needed(this);
        if (setup) { openMain(true,automatic); return; }
        if (checkingPanel) return;
        final Context app=getApplicationContext();
        final String desired=Kernel.effectiveMacPanelSpec(app);
        checkingPanel=true;
        new Thread(()->{
            final String running=Kernel.probeRunningMacPanelSpec(app);
            ui.post(()->{
                checkingPanel=false;
                if (isFinishing() || isDestroyed()) return;
                if (!BootStats.macDesktopRestartNeeded(running,desired)) { openMain(false,automatic); return; }
                String current=running==null||running.isEmpty()?"其他设置":running;
                new AlertDialog.Builder(this).setTitle("应用新的桌面分辨率")
                    .setMessage("新设置为 "+desired+"，正在运行的 macOS 为 "+current+"。\n\n立即重启 macOS 使新分辨率生效，未保存的文档可能丢失；"+
                        "选择「稍后」保留当前画面，新分辨率在下次冷启动时生效。")
                    .setPositiveButton("立即重启",(d,w)->restartMac(app))
                    .setNegativeButton("稍后",(d,w)->openMain(false,automatic))
                    .setNeutralButton("取消",null).show();
            });
        },"probe-mac-resolution").start();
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
