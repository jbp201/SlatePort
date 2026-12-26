# SPDX-License-Identifier: GPL-3.0-or-later
"""Bind the optional Mac target to the existing setup, download and install flow."""
import json
from pathlib import Path
import re

if __package__:
    from . import macos_archive
else:
    import macos_archive


def device(s, sub, beta):
    if not beta:
        # Resolve the key on each read and write: switching guests keeps this process alive.
        anchor = '        private static final String PREF = "mac_local_max_width";'
        s = sub(s, anchor, anchor + """
        private static String widthKey() {
            return MAC == MAC_LATEST ? PREF + "." + MAC_LATEST.build : PREF;
        }""")
        s = sub(s, "getString(PREF, AUTO.name())", "getString(widthKey(), AUTO.name())")
        s = sub(s, "putString(PREF, name())", "putString(widthKey(), name())")
        s = sub(s, """\
        static MacResolutionCap current(Context c) {
            String saved = c.getSharedPreferences("panel", Context.MODE_PRIVATE).getString(widthKey(), AUTO.name());
            try { return valueOf(saved); }
            catch (IllegalArgumentException e) { return AUTO; }
        }

        void save(Context c) {
            c.getSharedPreferences("panel", Context.MODE_PRIVATE).edit().putString(widthKey(), name()).apply();
        }""", """\
        static MacResolutionCap current(Context c) {
            android.content.SharedPreferences panel = c.getSharedPreferences("panel", Context.MODE_PRIVATE);
            String saved = panel.getString(widthKey(), null);
            String migrationKey = MacDisplayProfile.migratedKey(MAC.build);
            if (!panel.getBoolean(migrationKey, false)) {
                android.content.SharedPreferences slate = c.getSharedPreferences("slate", Context.MODE_PRIVATE);
                String resolutionKey = MacDisplayProfile.legacyKey("resolution", MAC.build);
                String modeKey = MacDisplayProfile.legacyKey("mode", MAC.build);
                saved = MacDisplayProfile.migrateCap(slate.contains(resolutionKey),
                        slate.getInt(resolutionKey, 0), slate.contains(modeKey), slate.getInt(modeKey, 0), saved);
                panel.edit().putString(widthKey(), saved).putBoolean(migrationKey, true).apply();
            }
            if (!MacDisplayProfile.validCap(saved)) saved = AUTO.name();
            try { return valueOf(saved); }
            catch (IllegalArgumentException e) { return AUTO; }
        }

        void save(Context c) {
            c.getSharedPreferences("panel", Context.MODE_PRIVATE).edit()
                    .putString(widthKey(), name())
                    .putBoolean(MacDisplayProfile.migratedKey(MAC.build), true).apply();
        }""")

    s = sub(s, "        void save(Context c) {", """\
        int effectiveMaxWidth(Context c) {
            if (this != AUTO) return maxWidth;
            android.os.PowerManager power = c.getSystemService(android.os.PowerManager.class);
            android.os.BatteryManager battery = c.getSystemService(android.os.BatteryManager.class);
            int thermal = android.os.Build.VERSION.SDK_INT >= 29 && power != null
                    ? power.getCurrentThermalStatus() : 0;
            boolean saver = power != null && power.isPowerSaveMode();
            int level = battery != null
                    ? battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) : -1;
            boolean charging = battery != null && battery.isCharging();
            return Plan.resolution(1920, thermal, saver, level, charging);
        }

        void save(Context c) {""")

    p = macos_archive.load_profile()
    if p["build"] != "26C91" or p["board"] != "j313ap":
        raise ValueError("expected the 26C91 J313AP profile")
    members = [p["members"][role] for role in macos_archive.ROLES]
    # fwprep checks inflated files by basename. Android plans the ZIP by full name and packed size.
    patch = Path(__file__).with_name("patches").joinpath("mac-26C91-install.patch").read_text("utf-8")
    if not re.search(rf'ipswSize:\s*{p["size"]},', patch):
        raise ValueError("native patch and IPSW size disagree")
    for role, field, length in (("DeviceTree", "deviceTree", "deviceTreeSize"),
                                ("Cryptex1,AppOS", "appCryptexImage", "appCryptexSize"),
                                ("Cryptex1,SystemOS", "cryptexImage", "cryptexSize"),
                                ("OS", "systemImage", "systemSize")):
        m = p["members"][role]
        if not re.search(rf'{field}:\s*"{re.escape(Path(m["path"]).name)}",\s*{length}:\s*{m["size"]},', patch):
            raise ValueError(f"native patch and profile disagree on {role}")

    names = ",\n                    ".join(json.dumps(m["path"]) for m in members)
    sizes = ", ".join(f'{m["packed"]}L' for m in members)
    s = sub(s, '    MAC("MacBookAir10,1",', '    MAC_DEFAULT("MacBookAir10,1",')
    anchor = "            65_000_000_000L, 16f / 9f, 1920),"
    s = sub(s, anchor, anchor + f"""
    MAC_LATEST("{p['model']}", "MacBook Air", "Mac", "macOS", "{p['version']}", "{p['build']}", "mac-{p['build']}",
            {json.dumps(p['url'])}, {p['size']}L,
            new String[] {{
                    {names}
            }},
            new long[] {{{sizes}}},
            new long[] {{18_000_000_000L, 6_440_000_000L, 10_000_000L, 10_000_000L, 300_000_000L}},
            65_000_000_000L, 16f / 9f, 1920),""")
    fields = []
    for key in ("method", "crc32", "size", "header", "offset"):
        values = [int(m[key], 16) if key == "crc32" else m[key] for m in members]
        name = "CRC" if key == "crc32" else key.upper()
        items = ", ".join(f"{v}L" for v in values)
        fields.append(f"    static final long[] MAC_{name} = {{{items}}};")
    digest = bytes.fromhex(p["sha256"])
    if len(digest) != 32:
        raise ValueError("expected IPSW SHA-256")
    items = ", ".join(str(i if i < 128 else i - 256) for i in digest)
    fields.append(f"    static final byte[] MAC_SHA256 = {{{items}}};")
    anchor = "    private static volatile Device current;"
    s = sub(s, anchor, anchor + """
    // Keep the upstream MAC identity tests and resolve the selected profile as a unit.
    static volatile Device MAC = MAC_DEFAULT;
    static void useMac(Device mac) {
        MAC = mac;
        current = mac;
    }
    static final boolean HAS_MAC_26C91 = """ + str(not beta).lower() + ";\n" + "\n".join(fields))
    # The same Apple model identifies both Mac profiles. It cannot disambiguate the build.
    s = sub(s, "MacResolutionCap.current(c).maxWidth,", "MacResolutionCap.current(c).effectiveMaxWidth(c),")
    return sub(s, "for (Device x : values()) if (x.model.equals(name)) d = x;",
               "for (Device x : listed()) if (x.model.equals(name)) d = x;")


def downloads(s, sub):
    s = sub(s, "        return plan;", """\
        if (device == Device.MAC_LATEST && !MacTarget.matches(plan))
            throw new Failed("26C91 ZIP 成员、偏移或校验码与档案不符", false);
        return plan;""")
    # Classify every existing final file before removing only confirmed bad members.
    s = sub(s, "    private long crc(File f) throws IOException {", """\
    java.util.List<String> verifyPrevious() throws IOException {
        status.phase = Phase.VERIFYING;
        return MacFirmwareRecovery.removeCorrupt(dir(context), device.members,
                Device.MAC_SIZE, Device.MAC_CRC, f -> crc(f));
    }

    private long crc(File f) throws IOException {""")
    return s


def service(s, sub):
    # Bind delayed service starts and cleanup requests to the version that requested them.
    for action in ("START", "CLEAN"):
        s = s.replace(f"new Intent(c, DownloadService.class).setAction({action})",
                      f'new Intent(c, DownloadService.class).setAction({action}).putExtra("build", MacTarget.current())')
    anchor = "        final boolean cleanup = CLEAN.equals(action);"
    s = sub(s, anchor, anchor + """
        if (running == null && (MacTarget.switching() || intent == null
                || !MacTarget.current().equals(intent.getStringExtra("build")))) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (running == null && !cleanup && Device.MAC == Device.MAC_LATEST) {
            String problem = MacTarget.prepareProblem(this, local != null);
            if (problem != null) {
                Toast.makeText(this, problem, Toast.LENGTH_LONG).show();
                FirmwareDownload.status.phase = FirmwareDownload.Phase.IDLE;
                FirmwareInstall.status.phase = FirmwareInstall.Phase.IDLE;
                stopSelf();
                return START_NOT_STICKY;
            }
        }""")
    s = sub(s, "                FirmwareStaging.clear(device.home(this));",
            "                MacTarget.clearUnfinished(device.home(this));\n"
            "                MacTarget.resetProgress(this);")
    return sub(s, "                    if (!FirmwareDownload.downloaded(this)) d.run();", """\
                    if (Device.MAC == Device.MAC_LATEST) {
                        try {
                            java.util.List<String> repaired = d.verifyPrevious();
                            if (!repaired.isEmpty()) {
                                String message = "26C91 检测到损坏组件 " + String.join("、", repaired)
                                        + "，已保留其它组件并单独续传。";
                                main.post(() -> Toast.makeText(this, message, Toast.LENGTH_LONG).show());
                            }
                        } catch (IOException e) {
                            if (d.isStopped()) {
                                FirmwareDownload.status.phase = FirmwareDownload.Phase.PAUSED;
                                return;
                            }
                            FirmwareDownload.status.error = e.getMessage();
                            FirmwareDownload.status.noSpace = false;
                            FirmwareDownload.status.phase = FirmwareDownload.Phase.FAILED;
                            main.post(() -> Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show());
                            return;
                        }
                    }
                    if (!FirmwareDownload.downloaded(this)) d.run();""")


def install(s, sub):
    s = sub(s, "            if (local != null && fd == null)", """\
            if (device == Device.MAC_LATEST && !MacTarget.canPrepare(context))
                throw new IOException("26C91 目录已有系统或暂存数据");
            if (local != null && fd == null)""")
    anchor = '                    .redirectError(new File(home, "fwprep.log"));'
    s = sub(s, anchor, anchor + """
            if (device == Device.MAC_LATEST) {
                b.command().add("-mac-build");
                b.command().add(device.build);
            }""")
    anchor = '                b.command().add("-local-ipsw");'
    s = sub(s, anchor, """\
                if (device == Device.MAC_LATEST) {
                    MacTarget.checkLocal(fd, () -> stopped);
                    try { Os.lseek(fd.getFileDescriptor(), 0, OsConstants.SEEK_SET); }
                    catch (android.system.ErrnoException e) { throw new IOException(e); }
                    if (!MacTarget.localMarker(home).createNewFile())
                        throw new IOException("请先清理未完成的 26C91 本地安装");
                }
""" + anchor)
    # fwprep can report a 26C91 preflight error and exit before opening its socket.
    s = sub(s, "            if (fd != null && !stopped) sendFirmwareFd(socketPath, fd);", """\
            IOException handoff = null;
            if (fd != null && !stopped) {
                try {
                    sendFirmwareFd(socketPath, fd);
                } catch (IOException e) {
                    if (device != Device.MAC_LATEST || process.isAlive()) throw e;
                    handoff = e;
                }
            }""")
    anchor = '            if (exit != 0 || !finished) throw new IOException(lastError != null ? lastError : "fwprep exited with " + exit);'
    s = sub(s, anchor, """\
            if (handoff != null && (lastError == null || lastError.trim().isEmpty() || (exit == 0 && finished)))
                throw handoff;
""" + anchor)
    s = sub(s, """\
            if (root.exists() && !deleteTree(root)) throw new IOException("cannot remove the old " + root);
            if (!staging.renameTo(root)) throw new IOException("cannot rename " + staging);""",
            """\
            if (device == Device.MAC_LATEST) {
                java.nio.file.Files.move(staging.toPath(), root.toPath());
                if (local != null) MacTarget.localMarker(home).delete();
            } else if (!staging.renameTo(root)) {
                throw new IOException("cannot rename " + staging);
            }""")
    s = sub(s, "            if (local != null)\n                new File(FirmwareDownload.dir(context)",
            "            if (device != Device.MAC_LATEST && local != null)\n                new File(FirmwareDownload.dir(context)")
    return sub(s, "            if (status.phase != Phase.DONE) deleteTree(staging);",
               "            if (device != Device.MAC_LATEST && status.phase != Phase.DONE) deleteTree(staging);")


def setup(s, sub):
    s = sub(s, "&& FirmwareStaging.exists(Kernel.home(this));",
            "&& (FirmwareStaging.exists(Kernel.home(this)) || MacTarget.pendingLocal(Kernel.home(this)));")
    s = sub(s, "        offerCleanup();\n        if (DownloadService.localRunning()) {", """\
        offerCleanup();
        if (device == Device.MAC_LATEST && !DownloadService.running() && !MacTarget.canPrepare(this)) {
            if (FirmwareInstall.status.phase == FirmwareInstall.Phase.FAILED)
                text(body, FirmwareInstall.status.error, 15, RED);
            text(body, hasStaging()
                    ? "上次安装未完成。请点「清理未完成的安装」，确认后可继续安装或重新选择本地 IPSW。下载进度和原系统会保留。"
                    : "26C91 的系统目录已存在，未覆盖。请返回启动页选择原系统。", 15, AMBER);
            return;
        }
        if (DownloadService.localRunning()) {""")
    s = sub(s, "        if (DownloadService.localRunning()) {", """\
        if (device == Device.MAC_LATEST && !DownloadService.running()
                && FirmwareDownload.status.phase == FirmwareDownload.Phase.FAILED) {
            if (FirmwareDownload.status.error != null)
                text(body, FirmwareDownload.status.error, 15, RED);
            if (FirmwareDownload.status.error != null
                    && FirmwareDownload.status.error.startsWith("26C91 ")
                    && FirmwareDownload.downloaded(this)) {
                text(body, "此组件当前无法安全替换，未清理下载目录或系统暂存。请检查提示中的组件名和文件状态后重试。", 14, GREY);
                return;
            }
        }
        if (DownloadService.localRunning()) {""")
    return sub(s, "        if (DownloadService.installing() || FirmwareDownload.downloaded(this) || DownloadService.localRunning()) {",
               """\
        if (Device.MAC == Device.MAC_LATEST && DownloadService.running()
                && ((DownloadService.localRunning() && FirmwareInstall.status.step < 0)
                || (!DownloadService.installing() && FirmwareDownload.status.phase == FirmwareDownload.Phase.VERIFYING))) {
            progressText.setText(getString(R.string.firmware_verifying));
            progressDetail.setText("正在核对 26C91 文件，请保持供电。");
            return;
        }
        if (DownloadService.installing() || FirmwareDownload.downloaded(this) || DownloadService.localRunning()) {""")


def documents(s, sub):
    # A persisted SAF grant for mac.downloads must never resolve into the other root.
    s = sub(s, "    static final String MAC_DOWNLOADS = rootId(Device.MAC, DOWNLOADS);", """\
    static String macDownloadsId() { return rootId(Device.MAC, DOWNLOADS); }
    private static boolean isMacDownloads(String id) {
        return id.equals(rootId(Device.MAC_DEFAULT, DOWNLOADS)) || id.equals(rootId(Device.MAC_LATEST, DOWNLOADS));
    }""")
    s = sub(s, "        return d.name().toLowerCase(Locale.ROOT) + \".\" + kind;",
            '        return (d == Device.MAC_DEFAULT ? "mac" : d.name().toLowerCase(Locale.ROOT)) + "." + kind;')
    s = sub(s, """\
        if (!Device.MAC.installed(c)) return null;
        return IosFileTree.macDownloads(c.getFilesDir(), Device.MAC.home(c));""", """\
        return macDownloads(c, Device.MAC);
    }

    private static File macDownloads(Context c, Device mac) {
        if (!mac.installed(c)) return null;
        return IosFileTree.macDownloads(c.getFilesDir(), mac.home(c));""")
    s = sub(s, "        if (MAC_DOWNLOADS.equals(root)) return macDownloads(getContext());", """\
        Device mac = Device.MAC;
        if (rootId(mac, DOWNLOADS).equals(root)) return macDownloads(getContext(), mac);""")
    s = sub(s, "        File downloads = macDownloads(ctx);\n        if (downloads != null) addRoot(c, Device.MAC,",
            "        Device mac = Device.MAC;\n        File downloads = macDownloads(ctx, mac);\n"
            "        if (downloads != null) addRoot(c, mac,")
    return s.replace("MAC_DOWNLOADS.equals(", "isMacDownloads(")


def inject(s, name, sub, *, beta):
    if name == "Device.java":
        return device(s, sub, beta)
    if name == "IosFiles.java":
        return documents(s, sub)
    if name == "MacApps.java":
        return s.replace("IosFiles.MAC_DOWNLOADS", "IosFiles.macDownloadsId()")
    if beta:
        return s
    if name == "SettingsActivity.java":
        s = sub(s, "MacDesktop.resolveLocalGeometry(cap.maxWidth, dm[0], dm[1], dm[2])",
                "MacDesktop.resolveLocalGeometry(cap.effectiveMaxWidth(this), dm[0], dm[1], dm[2])")
        s = sub(s,
                """\
            String detail = desktopOverride
                    ? getString(R.string.settings_mac_resolution_desktop_override)
                    : cap == Device.MacResolutionCap.AUTO
                            ? getString(R.string.settings_mac_resolution_auto_detail, dims) : dims;""",
                """\
            String detail = desktopOverride
                    ? getString(R.string.settings_mac_resolution_desktop_override)
                    : cap == Device.MacResolutionCap.AUTO ? "自适应 · " + dims : dims;""")
        s = sub(s, "        String[] labels = new String[choiceCaps.length];",
                "        String[] labels = new String[choiceCaps.length];\n"
                "        int[] adaptive = MacDesktop.resolveLocalGeometry("
                "Device.MacResolutionCap.AUTO.effectiveMaxWidth(this), dm[0], dm[1], dm[2]);")
        s = sub(s,
                """\
            labels[i] = choiceCaps[i] == 0
                    ? getString(R.string.settings_mac_resolution_auto_detail, dims) : dims;""",
                """\
            labels[i] = choiceCaps[i] == 0
                    ? "自适应 · " + adaptive[0] + "×" + adaptive[1] : dims;""")
        return s
    if name == "IdroidApp.java":
        return sub(s, "        super.onCreate();", "        super.onCreate();\n        MacTarget.restore(this);")
    if name == "FirmwareDownload.java":
        return downloads(s, sub)
    if name == "DownloadService.java":
        return service(s, sub)
    if name == "FirmwareInstall.java":
        return install(s, sub)
    if name == "SetupActivity.java":
        return setup(s, sub)
    return s
