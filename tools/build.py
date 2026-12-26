# SPDX-License-Identifier: GPL-3.0-or-later
"""Build SlatePort. Set SLATEPORT_BETA_DIR to the directory containing the pinned
beta-source.zip and beta.apk to opt into the local beta build and its tests.

Stable builds compile libikernel.so and libfwprep.so together from the pinned
Orbit source with SlatePort's macOS APFS, version and install patches.
"""
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED
import hashlib
import os
import re
import shutil
import subprocess
import sys
import urllib.request

import macos_target
import native_runtime
import shortcuts

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / ".cache"
WORK = ROOT / "build"
DIST = ROOT / "dist"
PKG = "io.github.jbp201.slateport"
UP = "dev.idroid.panel"
REPO = "jbp201/SlatePort"
NAME = "SlatePort"
VERSION = "0.11.0"
VERSION_MAJOR, VERSION_MINOR, VERSION_PATCH = map(int, VERSION.split("."))
VERSION_CODE = VERSION_MAJOR * 10_000 + VERSION_MINOR * 100 + VERSION_PATCH
SOURCE = ("https://codeload.github.com/tiann/iDroid/zip/refs/tags/v0.12.0",
          "9f4b21985832d8ea44065e81b6a8bdf0f22d4a7326b324c16b639eef2bfccc2f")
ENGINE = ("https://github.com/tiann/iDroid/releases/download/v0.12.0/iDroid-v0.12.0.apk",
          "3990d036f47aebf5391faa9812a79b5ca5a536f70c7f93c8b4c9f528ff3fada8")
# The upstream beta release URL moves. Use only this pair of local files.
BETA_REVISION = "efeddd5941aee0328b7cb70bcfdb78303b33244f"
BETA_VERSION = "0.12.0-281-gefeddd59"
BETA_SOURCE_SHA256 = "40617c93bcca2bcb521b8c02d6f5db4406f7dcfef792ae967e2bcd577092b9fe"
BETA_ENGINE_SHA256 = "02ec2c3ac54be34481f12a042715a4fa48d2558d1c23ae00a2b1948d774195bb"
# Reproducible archive entries. aapt2 already stamps its own output this way;
# files added here used to carry the wall clock, changing the APK hash per run.
ZIP_DATE = (1980, 1, 1, 0, 0, 0)


def add(dst, name, data, compress=ZIP_DEFLATED, attr=0o644 << 16):
    info = ZipInfo(name, ZIP_DATE)
    info.compress_type = compress
    info.external_attr = attr
    dst.writestr(info, data)


def check(path, digest):
    if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
        raise ValueError("SHA-256 mismatch: " + str(path))


def fetch(name, spec):
    url, digest = spec
    target = CACHE / name
    if not target.exists():
        tmp = target.with_suffix(".tmp")
        print("Fetching", url, flush=True)
        with urllib.request.urlopen(url, timeout=180) as src, tmp.open("wb") as dst:
            shutil.copyfileobj(src, dst)
        check(tmp, digest)
        tmp.replace(target)
    check(target, digest)
    return target


def beta_inputs():
    directory = os.environ.get("SLATEPORT_BETA_DIR")
    if directory is None:
        return None
    if not directory.strip():
        raise ValueError("SLATEPORT_BETA_DIR must point to the beta input directory")
    base = Path(directory).resolve(strict=True)
    source, engine = base / "beta-source.zip", base / "beta.apk"
    check(source, BETA_SOURCE_SHA256)
    check(engine, BETA_ENGINE_SHA256)
    with ZipFile(engine) as apk:
        if apk.read("assets/revision.txt").decode("ascii").strip() != BETA_REVISION:
            raise ValueError("Unexpected upstream beta APK revision")
    return source, engine


def sub(s, old, new):
    if s.count(old) != 1:
        raise ValueError("Unexpected upstream source: " + old[:60])
    return s.replace(old, new)


def slate_notice(beta):
    data = (ROOT / "NOTICE.md").read_bytes()
    if not beta:
        return data
    # Keep the stable notice byte-for-byte. Attribute the beta APK to the
    # matching commit, including its corresponding-source link.
    title, body = data.decode("utf-8").split("\n", 1)
    if not title.startswith("# SlatePort "):
        raise ValueError("Unexpected NOTICE.md title")
    body = sub(body, "tiann/iDroid v0.12.0", f"tiann/iDroid {BETA_VERSION}")
    body = sub(body, "tree/84de598348e94b9dc246fa59b4b42888b4da8d51", f"tree/{BETA_REVISION}")
    body = sub(body, "archive/refs/tags/v0.12.0.zip", f"archive/{BETA_REVISION}.zip")
    return f"# SlatePort {VERSION} (local beta)\n{body}".encode("utf-8")


def bridge(f, package):
    # Keep the native ABI of the unchanged upstream .so. Only these declaration-only
    # classes and two callbacks use its JNI names. Android identity is always PKG.
    methods = []
    def wrap(m):
        ret, name, args = m.groups()
        methods.append(f"    public static native {ret} {name}({args});")
        call = ", ".join(p.split()[-1] for p in args.split(",") if p.strip())
        prefix = "" if ret == "void" else "return "
        return f"static {ret} {name}({args}) {{ {prefix}{UP}.{f.stem}.{name}({call}); }}"
    text = re.sub(r"static native (\w+) (\w+)\(([^;]+?|)\);", wrap, f.read_text("utf-8"))
    if not methods:
        raise ValueError(f"missing JNI declarations in {f}")
    if f.stem == "DisplayLink":
        text = sub(text, "final class DisplayLink {", "public final class DisplayLink {")
        for name in ("onLayerShown", "onFrameSize"):
            text = sub(text, "private static void " + name, "public static void " + name)
            methods.append(f"    public static void {name}() {{ {PKG}.DisplayLink.{name}(); }}")
    f.write_text(text, "utf-8")
    java = ("// SPDX-License-Identifier: GPL-3.0-or-later\npackage " + UP
            + ";\nimport android.view.*;\nimport java.nio.ByteBuffer;\npublic final class "
            + f.stem + " {\n" + "\n".join(methods) + "\n}\n")
    (package / f.name).write_text(java, "utf-8")


def overlay(source, *, beta=False):
    app = Path("app")
    prefix = f"iDroid-{BETA_REVISION}/app/" if beta else "iDroid-0.12.0/app/"
    with ZipFile(source) as z:
        for e in z.infolist():
            if not e.filename.startswith(prefix) or e.is_dir():
                continue
            f = Path(e.filename.split("/", 1)[1])
            if ".." in f.parts or f.is_absolute():
                raise ValueError(f)
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_bytes(z.read(e))
    old = app / "src" / UP.replace(".", "/")
    java = app / "src" / PKG.replace(".", "/")
    java.parent.mkdir(parents=True, exist_ok=True)
    old.rename(java)
    old.mkdir()
    for f in [*java.glob("*.java"), *app.rglob("*.xml")]:
        s = f.read_text("utf-8").replace(UP, PKG)
        if f.suffix == ".xml":
            s = s.replace("iDroid", NAME)
        if f.name == "AndroidManifest.xml":
            s = sub(s, '    <uses-permission android:name="android.permission.CAMERA" />',
                    '    <uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />\n'
                    '    <uses-permission android:name="android.permission.CAMERA" />')
            s = s.replace('android:screenOrientation="portrait"', 'android:screenOrientation="unspecified"')
            start = s.index("            <intent-filter>")
            stop = s.index("        </activity>", start)
            filter_xml = s[start:stop]
            s = s[:start] + s[stop:]
            s = sub(s, '        <activity\n            android:name=".MainActivity"',
                    '        <activity android:name=".SlateActivity" android:exported="true"\n'
                    '            android:theme="@android:style/Theme.Material.NoActionBar">\n'
                    + filter_xml + '        </activity>\n        <activity\n            android:name=".MainActivity"')
        if f.name == "UpdateSite.java":
            s = s.replace("tiann/iDroid", REPO).replace("iDroid-", NAME + "-")
        if f.name in ("UpdateCheck.java", "SettingsActivity.java", "ExitReport.java"):
            s = s.replace('"iDroid ', '"SlatePort ').replace('"iDroid/', '"SlatePort/')
        if f.name == "SettingsActivity.java":
            s = s.replace('label(head, "iDroid"', 'label(head, "SlatePort"').replace('"- iDroid: "', '"- SlatePort: "')
            s = s.replace('"https://idroid.run"', '"https://github.com/' + REPO + '"')
            s = s.replace('"idroid.run"', '"SlatePort"')
        if f.name == "Device.java":
            s = sub(s, "d = PHONE;", "d = MAC;")
            s = sub(s, "{PHONE, PAD, MAC, WATCH, TV, HOMEVIEW}", "{MAC}")
            s = sub(s,
                    "        AUTO(0),\n        W1920(1920),",
                    "        AUTO(0),\n        W3840(3840),\n        W3360(3360),\n        W3200(3200),\n"
                    "        W2880(2880),\n        W2560(2560),\n        W2400(2400),\n        W1920(1920),")
        if f.name == "MacDesktop.java":
            if beta:
                # The beta moved the geometry into a portrait-aware five-argument overload.
                s = sub(s,
                        """    static int[] resolveLocalGeometry(int maxWidthCap, int displayW, int displayH, int displayDpi, boolean portrait) {
        int w = Math.max(displayW, displayH);
        int h = Math.min(displayW, displayH);
        if (w < 1280 || h < 720) {
            w = DEFAULT_WIDTH;
            h = DEFAULT_HEIGHT;
        }
        int cap = maxWidthCap > 0 ? Math.max(1280, Math.min(2560, maxWidthCap)) : 2560;
        if (w > cap) {
            h = Math.round(h * ((float) cap / w));
            w = cap;
        }
        w &= ~1;
        h &= ~1;
        // Caps below 2560 use recommended desktop DPI (<=160 ppi) so CoreDisplay keeps native 1.0x
        // scaling instead of picking a half-size 2.0x HiDPI mode on high-DPI tablet/phone panels.
        int ppi = (maxWidthCap > 0 && w < 2560)
                ? recommendedDpi(w, h)
                : (displayDpi >= 120 && displayDpi <= 1000 ? displayDpi : 416);
        return portrait ? new int[] {h, w, ppi} : new int[] {w, h, ppi};
    }""",
                        """    static int[] resolveLocalGeometry(int maxWidthCap, int displayW, int displayH, int displayDpi, boolean portrait) {
        // SlatePort: width caps up to 3840 px for the Y900 13 native 3840 x 2560 panel.
        int[] size = Plan.localGeometry(maxWidthCap, displayW, displayH);
        int w = size[0], h = size[1];
        // Caps below 2560 use recommended desktop DPI (<=160 ppi) so CoreDisplay keeps native 1.0x
        // scaling instead of picking a half-size 2.0x HiDPI mode on high-DPI tablet/phone panels.
        int ppi = (maxWidthCap > 0 && w < 2560)
                ? recommendedDpi(w, h)
                : (displayDpi >= 120 && displayDpi <= 1000 ? displayDpi : 416);
        return portrait ? new int[] {h, w, ppi} : new int[] {w, h, ppi};
    }""")
            else:
                s = sub(s,
                        """    static int[] resolveLocalGeometry(int maxWidthCap, int displayW, int displayH, int displayDpi) {
        int w = Math.max(displayW, displayH);
        int h = Math.min(displayW, displayH);
        if (w < 1280 || h < 720) {
            w = DEFAULT_WIDTH;
            h = DEFAULT_HEIGHT;
        }
        int cap = maxWidthCap > 0 ? Math.max(1280, Math.min(2560, maxWidthCap)) : 2560;
        if (w > cap) {
            h = Math.round(h * ((float) cap / w));
            w = cap;
        }
        w &= ~1;
        h &= ~1;
        // Caps below 2560 use recommended desktop DPI (<=160 ppi) so CoreDisplay keeps native 1.0x
        // scaling instead of picking a half-size 2.0x HiDPI mode on high-DPI tablet/phone panels.
        int ppi = (maxWidthCap > 0 && w < 2560)
                ? recommendedDpi(w, h)
                : (displayDpi >= 120 && displayDpi <= 1000 ? displayDpi : 416);
        return new int[] {w, h, ppi};
    }""",
                        """    static int[] resolveLocalGeometry(int maxWidthCap, int displayW, int displayH, int displayDpi) {
        // SlatePort: width caps up to 3840 px for the Y900 13 native 3840 x 2560 panel.
        int[] size = Plan.localGeometry(maxWidthCap, displayW, displayH);
        int w = size[0], h = size[1];
        // Caps below 2560 use recommended desktop DPI (<=160 ppi) so CoreDisplay keeps native 1.0x
        // scaling instead of picking a half-size 2.0x HiDPI mode on high-DPI tablet/phone panels.
        int ppi = (maxWidthCap > 0 && w < 2560)
                ? recommendedDpi(w, h)
                : (displayDpi >= 120 && displayDpi <= 1000 ? displayDpi : 416);
        return new int[] {w, h, ppi};
    }""")
            s = sub(s,
                    "        int[] auto = resolveLocalGeometry(0, displayW, displayH, displayDpi);\n"
                    "        List<Integer> kept = new ArrayList<>();\n"
                    "        int lastW = -1, lastH = -1;\n"
                    "        for (int cap : allCaps) {\n"
                    "            if (cap <= 0) {\n"
                    "                kept.add(0);\n"
                    "                continue;\n"
                    "            }\n"
                    "            if (cap > auto[0]) continue;",
                    "        int[] auto = resolveLocalGeometry(0, displayW, displayH, displayDpi);\n"
                    "        int physical = Math.max(displayW, displayH);\n"
                    "        if (physical < 1280 || Math.min(displayW, displayH) < 720) physical = DEFAULT_WIDTH;\n"
                    "        int widest = Math.min(MAX_WIDTH, physical);\n"
                    "        List<Integer> kept = new ArrayList<>();\n"
                    "        int lastW = -1, lastH = -1;\n"
                    "        for (int cap : allCaps) {\n"
                    "            if (cap <= 0) {\n"
                    "                kept.add(0);\n"
                    "                continue;\n"
                    "            }\n"
                    "            if (cap > widest) continue;")
        if f.name == "SetupActivity.java":
            s = sub(s, "else if (Setup.needsMacGuide(this)) step = Step.FIRST_BOOT;",
                    "else if (Setup.needsMacGuide(this)) step = Step.FIRST_BOOT;\n"
                    "        else if (opened == Device.MAC) step = Step.DEVICE;")
            s = sub(s, "        if (Kernel.hasFirmware(this)) {\n            item(R.string.firmware_title,",
                    "        if (SlateFlow.ready(this)) return;\n"
                    "        if (Kernel.hasFirmware(this)) {\n            item(R.string.firmware_title,")
            s = sub(s, "        boolean started = FirmwareDownload.have(this) > 0;",
                    "        if (SlateFlow.autoDownload(this, this::render)) return;\n"
                    "        boolean started = FirmwareDownload.have(this) > 0;")
        if f.name == "Setup.java":
            s = sub(s, "return new StatFs(Kernel.home(c).getPath()).getAvailableBytes();",
                    "return SpaceGuard.available(c, new StatFs(Kernel.home(c).getPath()).getAvailableBytes());")
            s = sub(s, 'return Kernel.hasFirmware(c) || freeStorage(c) >= needed\n'
                    '                || new File(Kernel.home(c), "setup-ignore-space").exists();',
                    'return Kernel.hasFirmware(c) || freeStorage(c) >= needed;')
        if f.name == "MacApps.java":
            s = sub(s, "private static void extract(Activity a, String name) {",
                    "private static void extract(Activity a, String name) {\n"
                    "        if (!SpaceGuard.canExtract(a, name)) return;")
        if f.name == "BackgroundService.java" and not beta:
            s = sub(s,
                    "new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)",
                    "new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK\n"
                    "                        | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)")
        if f.name == "FirmwareInstall.java":
            s = sub(s, "            AndroidFolder.stop(device);",
                    "            if (device == Device.MAC) MacDefaults.seed(staging);\n"
                    "            AndroidFolder.stop(device);")
        if f.name == "NetworkLink.java":
            # A resume or capabilities callback often repeats an unchanged route table.
            # Keep the DNS and Wi-Fi callbacks active even if IPv4 did not change.
            s = sub(s, "    private void refreshAll() {",
                    "    private byte[] publishedRoutes;\n\n    private void refreshAll() {")
            s = sub(s, "            try (DataOutputStream out = new DataOutputStream(new FileOutputStream(tmp))) {",
                    "            ByteArrayOutputStream routes = new ByteArrayOutputStream(64);\n"
                    "            try (DataOutputStream out = new DataOutputStream(routes)) {")
            s = sub(s, '            if (!tmp.renameTo(file)) throw new IOException("Cannot publish IPv4 routes");',
                    """            byte[] next = routes.toByteArray();
            if (!Arrays.equals(next, publishedRoutes) || !file.isFile()) {
                Files.write(tmp.toPath(), next);
                if (!tmp.renameTo(file)) throw new IOException("Cannot publish IPv4 routes");
                publishedRoutes = next;
            }""")
            s = sub(s, "    static synchronized void start(Context context, File home) {",
                    """    // Re-sample the active network after resume, including a missed handoff.
    static synchronized void refreshHost(Context context, File home) {
        if (current == null) { start(context, home); return; }
        if (!home.equals(current.file.getParentFile())) return;
        try {
            Network active = current.cm.getActiveNetwork();
            current.defaultNetwork = active;
            if (active != null) current.capabilities.remove(active);
            current.refreshAll();
        } catch (RuntimeException unavailable) {
            Log.w("SlatePort", "Network refresh unavailable");
        }
    }

    static synchronized void start(Context context, File home) {""")
            s = sub(s, "            defaultNetwork = network;\n            refreshAll();\n        }\n    }\n\n    @Override public void onCapabilitiesChanged",
                    "            if (!network.equals(defaultNetwork)) return;\n            refreshAll();\n        }\n    }\n\n    @Override public void onCapabilitiesChanged")
        if f.name == "MainActivity.java":
            s = sub(s,
                    "        if (mac || !panel.showsIos()) {\n            moveTaskToBack(true);\n        } else {\n            panel.home();\n        }",
                    "        if (mac) {\n            returnToLauncher();\n"
                    "        } else if (!panel.showsIos()) {\n            moveTaskToBack(true);\n        } else {\n            panel.home();\n        }")
            s = sub(s, "    private void syncPerformanceOverlay(boolean inPip) {",
                    """    void returnToLauncher() {
        if (macControls.isBarOpen()) macControls.closeBar();
        startActivity(new android.content.Intent(this, SlateActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
    }

    void showDisplayStatus(SlateConsole console) {
        console.showDisplayStatus(panel, this::currentDisplay);
    }

    private void syncPerformanceOverlay(boolean inPip) {""")
            s = sub(s, "        resumed = true;\n        refreshPowerState();",
                    """        resumed = true;
        if (mac && Kernel.hasFirmware(this)) {
            android.content.Context app = getApplicationContext();
            new Thread(() -> NetworkLink.refreshHost(app, Device.MAC.home(app)), "refresh-network").start();
        }
        refreshPowerState();""")
        # The beta registers its own listener and tracks keys per device. Keep its
        # entire input path intact, including the early return for macOS.
        if f.name == "MainActivity.java" and not beta:
            s = sub(s, "        if (!watch && !mac) {\n            getSystemService(android.hardware.input.InputManager.class).registerInputDeviceListener",
                    "        if (!watch) {\n            getSystemService(android.hardware.input.InputManager.class).registerInputDeviceListener")
            s = sub(s, "        if (!watch && !mac) {\n            getSystemService(android.hardware.input.InputManager.class).unregisterInputDeviceListener",
                    "        if (!watch) {\n            getSystemService(android.hardware.input.InputManager.class).unregisterInputDeviceListener")
            s = sub(s, "                @Override public void onInputDeviceRemoved(int id) { inputDevicesChanged(); }",
                    """                @Override public void onInputDeviceRemoved(int id) {
                    if (mac) {
                        if (macControls != null) macControls.releaseAllKeys();
                        if (panel != null) panel.cancelTouches();
                    }
                    inputDevicesChanged();
                }""")
            s = sub(s, "    private void inputDevicesChanged() {",
                    """    private void inputDevicesChanged() {
        if (mac) {
            if (macControls != null) macControls.updateHardwareKeyboard(getResources().getConfiguration());
            return;
        }""")
        if f.name == "MacControls.java":
            s = sub(s,
                    '        bar.addView(keyChip(context.getString(R.string.clip_title), v -> clipboard.run()));',
                    '        bar.addView(keyChip(context.getString(R.string.clip_title), v -> clipboard.run()));\n'
                    '        bar.addView(keyChip("控制台", v -> {\n'
                    '            if (getContext() instanceof android.app.Activity)\n'
                    '                SlateConsole.show((android.app.Activity) getContext());\n'
                    '        }));\n'
                    '        TextView desktop = keyChip("显示桌面", v -> {\n'
                    '            releaseLatchedModifiers();\n'
                    '            tapHid(MacKeyMap.androidKeyCodeToHid(android.view.KeyEvent.KEYCODE_F11), false);\n'
                    '        });\n'
                    '        desktop.setTooltipText("移开或恢复窗口（F11）");\n'
                    '        bar.addView(desktop);')
            s = shortcuts.inject(s, sub)
        if f.name == "PanelView.java":
            s = sub(s, "    private long linkFrames;           // guarded by lock",
                    "    private long linkFrames;           // guarded by lock\n"
                    "    private Runnable performanceFrameListener; // guarded by lock\n"
                    "    private long lastPerformanceDisplayFrames = -1; // guarded by lock\n"
                    "    private long lastPerformanceLinkFrames = -1; // guarded by lock")
            s = sub(s, """    void sampleFrames() {
        // The diagnostics window may be on a different display or running at a
        // different rate. Record the panel's rate alongside the frame sample.
        Display display = getDisplay();
        int hz = display == null ? 0 : Math.round(display.getRefreshRate());
        synchronized (lock) {
            if (stats != null && stats == Kernel.stats && !stats.ended())
                stats.sample(android.os.SystemClock.elapsedRealtime(), DisplayLink.frames() + linkFrames - linkBaseline,
                        externalHolder == null ? hz : 0);
        }
    }""", """    void performanceFrameListener(Runnable listener) {
        synchronized (lock) {
            performanceFrameListener = listener;
            lastPerformanceDisplayFrames = listener == null ? -1 : DisplayLink.frames();
            lastPerformanceLinkFrames = listener == null ? -1 : linkFrames;
        }
    }

    void sampleFrames() {
        // The diagnostics window may be on a different display or running at a
        // different rate. Record the panel's rate alongside the frame sample.
        Display display = getDisplay();
        int hz = display == null ? 0 : Math.round(display.getRefreshRate());
        long displayFrames = DisplayLink.frames();
        Runnable wake = null;
        synchronized (lock) {
            if (stats != null && stats == Kernel.stats && !stats.ended())
                stats.sample(android.os.SystemClock.elapsedRealtime(), displayFrames + linkFrames - linkBaseline,
                        externalHolder == null ? hz : 0);
            if (performanceFrameListener != null) {
                if (lastPerformanceDisplayFrames >= 0 &&
                        (displayFrames > lastPerformanceDisplayFrames || linkFrames > lastPerformanceLinkFrames))
                    wake = performanceFrameListener;
                lastPerformanceDisplayFrames = displayFrames;
                lastPerformanceLinkFrames = linkFrames;
            }
        }
        if (wake != null) post(wake);
    }""")
            s = sub(s, "    PerformanceSnapshot performanceSnapshot() {",
                    """    long bitmapFrameSize() {
        synchronized (lock) {
            return frame == null ? 0 : ((long) frame.getWidth() << 32) | frame.getHeight();
        }
    }

    PerformanceSnapshot performanceSnapshot() {""")
            s = sub(s, "    private static boolean isStylus(MotionEvent e, int pointerIndex) {",
                    """    private boolean slatePenDown;

    // The Mac surface accepts an absolute pointer. Keep finger gestures and
    // physical mouse paths separate, including while using relative touch.
    private boolean handleMacPen(MotionEvent event) {
        if (!mac || link == null || !showsIos() || event.getPointerCount() == 0) return false;
        if (externalHolder != null || !isStylus(event, 0)) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cancelContacts(timeOf(event));
            slatePenDown = true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL ||
                action == MotionEvent.ACTION_HOVER_EXIT) slatePenDown = false;
        if (action == MotionEvent.ACTION_HOVER_EXIT && mouseButtons == 0) {
            mouseHasLast = false;
            return true;
        }
        int buttons = PenButtons.mask(slatePenDown, event.getButtonState(),
                action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_HOVER_EXIT ||
                action == MotionEvent.ACTION_UP);
        updateMousePointer(event, getWidth(), getHeight(), false, buttons);
        return true;
    }

    private static boolean isStylus(MotionEvent e, int pointerIndex) {""")
            for method in ["onHoverEvent", "onTouchEvent", "onGenericMotionEvent"]:
                anchor = f"    public boolean {method}(MotionEvent e) {{"
                s = sub(s, anchor, anchor + "\n        if (handleMacPen(e)) return true;")
            s = sub(s, "    void cancelTouches() {", "    void cancelTouches() {\n        slatePenDown = false;")
        if f.name == "PerformanceOverlay.java":
            s = sub(s, "final class PerformanceOverlay extends TextView {",
                    "final class PerformanceOverlay extends TextView {\n"
                    "    private final PerformancePollCadence cadence = new PerformancePollCadence();")
            s = sub(s, "    private final PanelView panel;",
                    "    private final PanelView panel;\n"
                    "    private final Runnable frameActivity = this::onFrameActivity;")
            s = sub(s, "            update();\n            postDelayed(this, SAMPLE_MS);",
                    "            postDelayed(this, update());")
            s = sub(s, "        removeCallbacks(sample);\n        running = true;",
                    "        removeCallbacks(sample);\n        resetCadence();\n        running = true;")
            s = sub(s, "        running = false;\n        removeCallbacks(sample);",
                    "        running = false;\n        removeCallbacks(sample);\n        resetCadence();")
            s = sub(s, "    private String readDriver() {",
                    """    private void resetCadence() {
        if (cadence.reset()) panel.performanceFrameListener(null);
        panel.removeCallbacks(frameActivity);
    }

    private void setFrameListener(boolean enabled) {
        if (cadence.updateFrameListener(enabled))
            panel.performanceFrameListener(enabled ? frameActivity : null);
    }

    private void onFrameActivity() {
        if (!running) return;
        setFrameListener(false);
        removeCallbacks(sample);
        post(sample);
    }

    private String readDriver() {""")
            s = sub(s, "    private void update() {", "    private long update() {")
            s = sub(s, "        if (reconnected) {\n            driver = readDriver();",
                    "        if (reconnected) {\n            resetCadence();\n            driver = readDriver();")
            s = sub(s, "            renderWaiting(state);\n            return;\n        }\n        if (driver == null && displays > displayFrames)",
                    "            renderWaiting(state);\n            return SAMPLE_MS;\n        }\n"
                    "        boolean flowing = displays > displayFrames || state.linkFrames > linkFrames;\n"
                    "        if (driver == null && displays > displayFrames)")
            s = sub(s, "        if (!s.valid) {\n            renderWaiting(state);\n            return;\n        }\n        renderSample(s, state);",
                    "        if (!s.valid) {\n            resetCadence();\n            renderWaiting(state);\n            return SAMPLE_MS;\n        }\n"
                    "        renderSample(s, state);\n"
                    "        long delay = cadence.nextDelayMillis(flowing, state.connected && state.panelOn);\n"
                    "        setFrameListener(delay == PerformancePollCadence.IDLE_MS);\n"
                    "        return delay;")
            s = sub(s, '        setText(first + "\\n" + secondLine(state));',
                    '        renderText(first + "\\n" + secondLine(state));')
            s = sub(s, '        setText(formatFirstLine(s, modeHz()) + "\\n" + secondLine(state));',
                    '        renderText(formatFirstLine(s, modeHz()) + "\\n" + secondLine(state));')
            s = sub(s, "    private static String secondLine(PanelView.PerformanceSnapshot state) {",
                    """    private void renderText(String text) {
        // Even identical TextView.setText calls schedule an Android redraw.
        if (!android.text.TextUtils.equals(getText(), text)) setText(text);
    }

    private static String secondLine(PanelView.PerformanceSnapshot state) {""")
        if f.suffix == ".java":
            if f.name in ("SetupActivity.java", "MainActivity.java"):
                s = s.replace("UpdateCheck.onLaunch(this);", "// Check updates explicitly in Settings.")
            s = macos_target.inject(s, f.name, sub, beta=beta)
        f.write_text(s, "utf-8")
    for name in ("DisplayLink", "VideoFrames", "CameraYuv", "AvcProtocol"):
        bridge(java / (name + ".java"), old)
    for f in (ROOT / "app").glob("*.java"):
        shutil.copyfile(f, java / f.name)
    if beta:
        # The beta also requires a context when shutting down its kernel.
        for filename, before, after in (
            ("SlateConsole.java", "Kernel.shutdownAll();", "Kernel.shutdownAll(a.getApplicationContext());"),
            ("BackgroundService.java", 'new MediaSession(this, "iDroid")', 'new MediaSession(this, "SlatePort")'),
            ("FirmwareDownload.java", "the archive lacks members iDroid needs", "the archive lacks members SlatePort needs"),
            ("LogShare.java", "Bytes omitted by iDroid: ", "Bytes omitted by SlatePort: "),
            ("SlateActivity.java", "iDroid 0.12.0 ", f"iDroid {BETA_VERSION} "),
        ):
            target = java / filename
            target.write_text(sub(target.read_text("utf-8"), before, after), "utf-8")
    for suffix in ("foreground", "monochrome"):
        shutil.copyfile(ROOT / "app" / "mark.xml", app / "res/drawable" / f"ic_launcher_{suffix}.xml")


def run(*args):
    subprocess.run([str(x) for x in args], check=True)


def native_libraries():
    return native_runtime.build(fetch("orbit-src.zip", native_runtime.SOURCE),
                                test=os.environ.get("SLATEPORT_TEST_NATIVE") == "1")


def build():
    beta = beta_inputs()
    ks = CACHE / "local.p12"
    if beta is None:
        source = fetch("source.zip", SOURCE)
        engine = fetch("engine.apk", ENGINE)
        native = native_libraries()
    else:
        native = {}
        source, engine = beta
        print(f"Using pinned iDroid beta {BETA_VERSION} ({BETA_REVISION})", flush=True)
        if not ks.is_file():
            raise FileNotFoundError("Beta builds require the existing .cache/local.p12")
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"])
    jar = next(p for p in (sdk / "platforms/android-37.0/android.jar",
                           sdk / "platforms/android-37/android.jar") if p.exists())
    bt = sdk / "build-tools" / os.getenv("SLATE_BUILD_TOOLS", "36.1.0")
    def exe(name):
        return bt / (name + (".exe" if os.name == "nt" else ""))
    if WORK.is_symlink() or WORK.resolve() != ROOT / "build":
        raise ValueError("Invalid build directory")
    if WORK.exists():
        shutil.rmtree(WORK)
    WORK.mkdir()
    os.chdir(WORK)
    overlay(source, beta=beta is not None)
    for d in ("gen", "classes", "stubs", "dex"):
        Path(d).mkdir()
    run(exe("aapt2"), "compile", "--dir", "app/res", "-o", "resources.zip")
    run(exe("aapt2"), "link", "-o", "app.apk", "-I", jar, "--manifest", "app/AndroidManifest.xml",
        "--java", "gen", "--version-code", str(VERSION_CODE), "--version-name", VERSION, "resources.zip")
    def compile_java(dirs, out, cp):
        paths = sorted(f.as_posix() for folder in dirs for f in Path(folder).rglob("*.java"))
        Path("sources.txt").write_text("\n".join(paths), "utf-8")
        run("javac", "-encoding", "UTF-8", "--release", "8", "-Xlint:-options", "-cp",
            os.pathsep.join(map(str, cp)), "-d", out, "@sources.txt")
    libs = sorted(Path("app/libs/runtime").glob("*.jar"))
    compile_java(["app/hidden-api"], "stubs", [jar])
    compile_java(["app/src", "gen"], "classes", [jar, "stubs", *libs])
    run("jar", "cf", "program.jar", "-C", "classes", ".")
    run("java", "-cp", bt / "lib/d8.jar", "com.android.tools.r8.D8", "--lib", jar,
        "--min-api", "26", "--output", "dex", "program.jar", *libs)
    with ZipFile(engine) as src, ZipFile("app.apk", "a", ZIP_DEFLATED) as dst:
        replacements = {"lib/arm64-v8a/" + name: path for name, path in native.items()}
        for f in Path("dex").glob("*.dex"):
            add(dst, f.name, f.read_bytes())
        for e in src.namelist():
            if e.startswith("lib/arm64-v8a/") or e.startswith("assets/"):
                if e.startswith("assets/share/"):
                    continue  # the upstream-branded iOS helper is not used for macOS
                info = src.getinfo(e)
                data = replacements[e].read_bytes() if e in replacements else src.read(e)
                add(dst, e, data, info.compress_type, info.external_attr)
        add(dst, "assets/SlatePort-NOTICE.md", slate_notice(beta is not None))
    run(exe("zipalign"), "-P", "16", "-f", "4", "app.apk", "aligned.apk")
    if beta is None and not ks.exists():
        run("keytool", "-genkeypair", "-keystore", ks, "-storepass", "android", "-keypass", "android",
            "-alias", "local", "-keyalg", "RSA", "-keysize", "3072", "-validity", "8000",
            "-dname", "CN=SlatePort local test")
    apk = DIST / ("SlatePort-v" + VERSION + ".apk")
    signer = ["java", "-jar", bt / "lib/apksigner.jar"]
    run(*signer, "sign", "--ks", ks, "--ks-pass", "pass:android", "--out", apk, "aligned.apk")
    run(*signer, "verify", "--verbose", apk)
    print(apk, hashlib.sha256(apk.read_bytes()).hexdigest())


if __name__ == "__main__":
    for d in (CACHE, DIST):
        d.mkdir(exist_ok=True)
    build()
