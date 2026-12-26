# 实现与验证

## 应用边界

SlatePort 的入口为 `io.github.jbp201.slateport.SlateActivity`。它负责存储预算、显示策略、支持目标信息和 Mac 启动决策。向导在本地完成检查，并通过上游 DownloadService 在线准备 macOS 27.2.1 固件，或使用本地 IPSW 向导。固件就绪后由 MainActivity 启动兼容层。Android 宿主的 Linux 内核、文件系统和 Vulkan 仍负责底层执行。没有平板固件、引导分区或硬件驱动刷写步骤。

构建脚本固定源码与原生库的配套版本。对上游的修改在打包阶段应用，若待修改代码结构不符，构建中止。四个仅保留 JNI 原生声明的类沿用二进制接口名称，图形帧事件转发到新包名下的显示组件。更新检查指向本项目。APK 签名由本地构建者管理。

## 设计参考

关注了未合并的 [平板方向 #4783](https://github.com/tiann/iDroid/pull/4783)、[系统入口 #4939](https://github.com/tiann/iDroid/pull/4939) 和 [存储统计 #4942](https://github.com/tiann/iDroid/pull/4942)。本项目针对单台平板上的 macOS 场景自行实现入口、预算与横屏体验，未整体合并这些补丁。前台独占物理键盘等能力仍需上游支持。

## 测试范围

- JVM 测试覆盖空间、部分下载、温控、低电量、自动下载条件、版本排序、错误机型和异常地址。
- Windows 运行 Android SDK 工具编译并校验 APK 的 v2、v3 签名。构建后测试检查原生库、入口、许可证和 JNI 桥接。
- Android 16 模拟器测试安装、冷启动、横屏、空间不足、预算调节、显示模式和目录请求。README 配图来自这个低容量测试环境。

## Y900 13 实机记录

2026-12-25，SlatePort v0.1.0 在一台国行 TB522FU（16 GB，Android 17，Linux 6.6.139）完成以下检查。在测试前后，Android 报告的 Bootloader 状态均为锁定，验证启动为 green。没有改动启动分区。该机在进入向导前已解除子进程限制。

| 操作 | 观察结果 |
| --- | --- |
| 检查处理器、内核、内存、存储和 GPU | 全部通过，实际启动后能看到桌面和应用窗口 |
| 校验版本 | Apple 目录显示 27.3.1（26C91）。此次测试只安装适配的 27.2.1（26B131） |
| 首装 | 约 13.7 GB 组件下载完成，自动解包、建立数据卷并打开登录窗口，本地登录后进入桌面 |
| 检查运行环境 | 终端 `sw_vers` 报告 macOS 27.2.1，构建 26B131，`uname -m` 报告 arm64 |
| 触控输入 | 从 Dock 打开计算器，输入 16 × 9 得到 144，可拖动 Finder 窗口 |
| 文件与网络 | 在 Downloads 创建文本文件、写入并回读，Finder 可以显示文件。Safari 打开了 HTTPS 测试网页 |
| 返回 Android 再打开 | 启动页报告应用数据约 31.7 GiB。再次进入 macOS 保留原有窗口 |

已观察到从终端删除测试文件后，已打开的 Finder 窗口未立即刷新。初次启动可能先显示黑屏和指针。此记录仅覆盖一台设备和一次安装，未验证系统级账号、第三方软件兼容性、长期稳定性、完整关机后的重复启动和系统升级。测试软件包的签名、哈希及来源见 [v0.1.0 发布页](https://github.com/jbp201/SlatePort/releases/tag/v0.1.0)。

### 0.2.0 追加验证

在 TB522FU 上从 0.1.0 覆盖升级，已安装的系统保留并再次启动，中文偏好在重新登录后保持。已验证访达、日历、终端和系统设置的中文界面。登录窗口和部分文件夹名仍可能显示英文。新安装的偏好初始化以合成目录测试，未重新安装整套固件。

联想键盘套的字母键盘和触控板在 Android 分别注册。用户在 0.1.0 的计算器中用触控板单击清除，再用实体键盘输入数字，平板画面与输入一致。0.2.0 的设备面板识别到这两个接口，并增加了移除设备时的输入释放。外接鼠标、手写笔、系统组合键与多指手势未完成实物验证。笔只映射指针与侧键，暂不传递压力、倾角。

本次实测中 Apple 网站和公开商店网页能从来宾终端访问。安卓侧三个测试站点均能返回 HTTP 状态，但来宾访问 GitHub 的连接曾超时。App Store 和音乐仍显示连接失败。普通网络可达不代表 Apple 服务已通过认证。账户问题见 [上游 #2377](https://github.com/tiann/iDroid/issues/2377)，应用网络差异见 [上游 #210](https://github.com/tiann/iDroid/issues/210)。未修改系统 DNS、证书、账号或设备身份。

### 0.3.0 桌面分辨率选择

SlatePort 0.3.0 在启动页「桌面显示」提供自适应档和 10 档手动桌面分辨率。Y900 13 的原生面板为
3840×2560（3:2），各档在该屏上对应：

| 手动档宽度 | 实际桌面像素（Y900 13） | 备注 |
| --- | --- | --- |
| 3840 | 3840×2560 | 原生 4K，面板原生分辨率 |
| 3360 | 3360×2240 | 3:2 |
| 3200 | 3200×2134 | 高度取偶数 |
| 2880 | 2880×1920 | 3:2 |
| 2560 | 2560×1706 | 与旧版 AUTO 上限相同 |
| 2400 | 2400×1600 | 3:2 |
| 1920 | 1920×1280 | 旧版「清晰」档 |
| 1600 | 1600×1066 | 旧版「均衡」档 |
| 1440 | 1440×960 | 3:2 |
| 1280 | 1280×854 | 旧版「轻量」档 |

自适应档保留旧版行为：冷启动前读取温度、省电与电池状态，在 1280、1600、1920 px 宽度上限之间选择。
0.2.0 的旧偏好会自动迁移；旧「清晰/均衡/轻量」分别对应 1920/1600/1280。

实现上，`tools/build.py` 在打包阶段为上游 `Device.MacResolutionCap` 增加 3840、3360、3200、2880、
2560、2400 六个档位，并把 `MacDesktop.resolveLocalGeometry` 的尺寸计算交给 `Plan.localGeometry`：
≤2560 的旧档位保持只缩小不放大，新的显式高档位可按屏幕宽高比放大到目标宽度（上限 3840，高取偶数）。
因此即使 Android 当前显示模式低于面板原生分辨率，选 3840 仍按比例得到原生 3840×2560。DPI 仍按上游
规则计算：宽度小于 2560 的手动档使用推荐桌面 DPI（120/144/160），≥2560 的档位使用设备显示 DPI，
以保留高 DPI 面板的 HiDPI 呈现。启动页在启动 macOS 前会比较 `Kernel.effectiveMacPanelSpec` 与正在运行的
面板规格：若不同，弹窗让用户选择「立即重启」「稍后」（保留当前画面，下次冷启动生效）或「取消」。
设置保存在应用私有偏好中；不修改 Android 系统分辨率、分区或刷机设置。

验证边界：本版通过 68 项 JVM 单测（含九档 3:2 几何与旧上游几何回归向量）、APK 结构/签名/原生库检查，
以及对生成后 `MacDesktop.resolveLocalGeometry` 的独立编译核对（3840×2560@设备DPI、上游旧向量不变、
11 个候选档位全部保留）。发布时未连接 Y900 13，**新分辨率在实机上的显示、触控坐标、性能、温度与重启
流程尚未实测**；若出现异常，可在启动页改回 1920×1280 或 1280×854 并重启 macOS。

## 上游 beta 构建基线（仅本地实验，默认不启用）

主线在 v0.3.0 之后并入了一份 opt-in 的上游 beta 构建基线，用于验证下一版引擎升级，不改变默认
v0.12.0 构建与已发布 v0.3.0 资产。使用方式：把上游 beta 源码包与配套 APK 放在同一目录（当前证据
目录为 `research\`，含 `beta-source.zip` 与 `beta.apk`），然后：

```powershell
$env:SLATEPORT_BETA_DIR='E:\ai\21\research'
python tools/build.py
python tools/test.py E:\ai\21\research\catalog.xml
python tools/overlay_audit.py --variant beta E:\ai\21\research\beta-source.zip
```

- 输入固定：iDroid beta `0.12.0-281-gefeddd59`，源码修订 `efeddd5941aee0328b7cb70bcfdb78303b33244f`；
  `build.py` 校验 `beta-source.zip`、`beta.apk` 的固定 SHA-256 及 APK 内 `assets/revision.txt`；构建必须
  使用已有 `.cache/local.p12`（不会为 beta 生成新密钥）。beta APK 仍标 0.3.0/300，内嵌 NOTICE 标
  `# SlatePort 0.3.0 (local beta)` 并指向 beta 对应源码；不要把它当作公开发布版。
- 与 v0.12.0 的 overlay 差异：beta 的 `MainActivity` 已原生接好输入设备监听/移除与 `MacControls` 按键释放，
  因此 SlatePort 旧版相关 4 条键盘/触摸取消/硬件键盘同步补丁在 beta 路径全部跳过（用户已明确不做键盘修复）；
  beta 的 `MacDesktop.resolveLocalGeometry` 新增 portrait 参数的 5 参重载，`Plan.localGeometry` 的高分辨率
  扩展只替换该 5 参方法体，并保留竖屏交换宽高的返回逻辑；beta 的 `DisplayLink.setSurface` 多一个
  `boolean companion` 参数，由现有 JNI 桥按声明签名生成转发，编译/静态核对通过但运行时语义未实测。
- 验证结果：未设置环境变量时稳定版重建 SHA-256 与 v0.3.0 发布值 `97354b94…3782` 完全一致；beta 路径
  连续两次构建 SHA-256 均为 `52eab3bd45921e88f5cb5e71b717d41bbb1ed617014b6e7ececa37d0a3f60e32`；
  68 项 JVM 单测通过；APK 结构检查通过（108 条目、14 个原生库与 beta 引擎逐字节一致、revision 正确、
  无旧包 MainActivity、无固件/密钥后缀）；锚点审计稳定 21/21、beta 17/17；签名证书指纹仍为
  `2f97bd38…22db0`。**beta 引擎尚未在 Y900 13 实机运行验证，也未将默认构建切换到 beta。**

### 0.3.0 实机验证（2026-12-25 23:36–23:40，Y900 13 / TB522FU，Android 17）

- 设备 `HA2JCVYA`，`wm size` 报告物理 2560×3840（横屏 3840×2560），density 400。电脑上原装
  versionName 0.2.0/versionCode 200；执行 `adb install -r SlatePort-v0.3.0.apk` 成功升级到
  0.3.0/300，`lastUpdateTime 23:36:36`，数据保留。
- 启动页实测显示「本机环境已就绪」「已识别 触屏 · 键盘 · 触控板」；打开「桌面分辨率（macOS 画面）」
  可见全部 10 档：原生 4K 3840×2560、3360×2240、3200×2134、2880×1920、2560×1706、2400×1600、
  1920×1280、1600×1066、1440×960、1280×854，另有自适应档。选择原生 4K 后启动页显示
  「原生 4K ›」「下次冷启动桌面 3840 × 2560 px」。
- 此时 macOS 未运行：点击「启动 macOS」直接进入 MainActivity，约 30 秒后显示 macOS 登录界面
  （Darwin 用户、Password: darwin 提示、山丘壁纸），整屏 3840×2560 无黑边，文字与指针清晰。
  未输入任何密码或登录账户，登录由用户自行完成。
- macOS 运行中（`ps -A` 可见多个 `libikernel.so` 进程）用 `am start -f 0x04000000 ...SlateActivity`
  回到启动页，改选 1920×1280 后点「启动 macOS」：弹出「应用新的桌面分辨率」提示，正文
  「新设置为 1920x1280@160，正在运行的 macOS 为 3840x2560@400」，按钮为「立即重启 / 稍后 / 取消」。
  点「取消」后 macOS 继续运行；再把分辨率选回原生 4K，启动页显示 3840 × 2560。**未实际点击重启**，
  因此其它档位的真实切换、重启耗时、触控坐标、性能/发热与长时间稳定性仍未验证。
- 证据截图（research 目录，原始 3840×2560）：`v030_launcher.png`、`v030_res_dialog.png`、
  `v030_native_selected.png`、`v030_after_launch.png`、`v030_native_boot1.png`、
  `v030_restart_prompt.png`、`v030_native_restored.png`。测试完成后 macOS 会话仍在后台运行，启动页保留
  原生 4K 选择；未卸载、未清除应用数据。

## 0.4.0 文件内控制台、自动更新与资源设置

- **返回与控制台**：`build.py` 给上游 `MainActivity.backWithoutGesture()` 打补丁，macOS 下按返回键/返回手势改为
  `SlateActivity`（CLEAR_TOP|SINGLE_TOP），macOS 会话留在后台；`MacControls` 键盘条在「剪贴板」后追加「控制台」chip，
  调用 `SlateConsole.show(Activity)`；`SlateActivity` 顶栏也新增「控制台」。控制台提供返回启动页、应用设置、
  性能与资源、重启 macOS（确认）、关闭 macOS（确认后 `Kernel.shutdownAll()`、关闭任务并结束进程，实测
  `libikernel.so` 进程归零）、检查更新。控制台与性能面板采用统一的深色圆角界面。
- **性能与资源**：读取 `ActivityManager.MemoryInfo` 显示总内存/可用/阈值，并说明默认动态共享 Android 全部可用内存、
  不设固定上限（Android LMK 回收）；显示并切换 `Gpu.RefreshMode`（自动/60/30；自动不加刷新率上限）、
  `Gpu.DriverMode`（AUTO/TURNIP/PANVK/SYSTEM）、`PerformanceOverlay.enabled/setEnabled`；
  在应用私有 `ikernel.args` 中增删 `--p-cores` + `WindowServer,WindowManager,Finder` 或 `--home-cores`。
  刷新率/驱动/CPU 参数重启 macOS 后生效；开关状态写回原偏好/参数文件，可再次点击关闭。
- **空间预算**：`Plan.MIN=16, MAX=1024, STEP=4`；`SpaceGuard.budget` 将旧值钳制并量化到 4 GiB；SeekBar 按 STEP 计算。
- **自动更新**：`SlateUpdater` 在 `SlateActivity.onCreate` 每次进程启动检查一次 GitHub
  `https://api.github.com/repos/jbp201/SlatePort/releases?per_page=20`（含预发布、排除 draft），取最高且大于当前
  `versionName` 的版本；资产名需匹配 `SlatePort-*.apk` 且下载地址以项目 Release 下载前缀开头。发现新版弹窗显示更新说明；
  下载前检查 `canRequestPackageInstalls()`，未授权时暂存 pending 并跳转 `ACTION_MANAGE_UNKNOWN_APP_SOURCES`，返回自动继续；
  `DownloadManager` 下载到应用外部下载目录，轮询完成后校验 GitHub `digest`（`sha256:`）再调用系统安装器
  （`ACTION_VIEW` + application/vnd.android.package-archive + GRANT_READ_URI_PERMISSION）。`AndroidManifest.xml`
  通过 build.py 增加 `REQUEST_INSTALL_PACKAGES`。`SlateConsole` 提供手动检查，结果/失败以 Toast 显示并写入
  `SlatePortUpdate` 日志。
- **验证（最终 0.4.0/400，含重做后的控制台 UI）**：73 项 JVM 测试通过；APK 结构/签名/原生库/内嵌 NOTICE 0.4.0 检查通过；
  连续两次构建同 SHA-256 `e32e72c80521c60359e2dc81513927ca4a829ef01e740c0260679ea5c154d381`。Y900 13 实机：`adb install -r` 成功覆盖；最终控制台与性能面板截图 `research\v040_console.png`、`research\v040_perf.png`，性能浮层开关原位切换并恢复；老版功能验证覆盖控制台菜单、
  性能与资源面板全部按钮可见；自动更新检查日志 `already latest 0.4.0`；macOS 运行中硬件返回键回到 `SlateActivity`
  且 `libikernel.so` 进程仍存活；顶部短条展开键盘条后「控制台」chip 打开控制台；「关闭 macOS」后内核进程数 0，
  重新打开应用正常；「重启 macOS」后重新进入 MainActivity 且内核进程恢复。更新下载/安装全流程待在发布 0.4.0 后用
  较低版本测试构建验证。macOS Apple ID/iCloud/App Store 的 iauth 适配尚未实现（见 docs/research 调研）。

## 0.4.1 macOS 账户与 App Store 兼容实验（2026-12-26）

- **问题定位**：官方 v0.12.0 的 `fwprep` 在 macOS 准备阶段关闭 Apple Account/AMS/Store 的一组作业
  （`appleaccountd`、`amsaccountsd`、`amsengagementd`、`commerce` 等），且 `ikernel` 未建模 macOS AppleKeyStore
  的用户 bag 状态，导致登录链路无法推进。上游 PR #4490 提出了按需保留账户服务 + 软件钥匙串模型，但未合并；
  下游 `enoootina/iDroid` 的 `orbit-account` 分支已包含并继续修正这些代码。
- **实现**：v0.4.1 稳定构建把下游 `orbit-account` 提交 `f9bc4dc` 的 `libikernel.so`、`libfwprep.so`
  覆盖到官方 v0.12.0 运行库之上；`build.py` 固定快照 SHA-256，`test.py` 对两库检查兼容快照来源、
  对其余库检查仍与官方字节一致。未修改 SlatePort Java 功能逻辑。
- **验证**：连续两次构建 SHA-256 `2774ec3233c8fff1bc06658032e3a7ec3469d209cba5dccb72de8fee37a2fa3b`（35,086,223 字节）；
  73 项 JVM 测试及 APK 结构/通知/JNI 检查通过。Y900 13：覆盖安装保留数据，启动并登录 macOS 桌面；
  App Store 成功加载探索页的真实推荐内容与文章详情；系统设置 → Apple 账户显示可输入邮箱/电话的登录页；
  最终 v0.4.1 冷启动复验通过。**真实 Apple ID 登录、iCloud 同步、购买/下载安装未验证**（未输入任何真实凭据）。
- **4K 缩放**：现场看到系统设置 → 显示器的 3840×2560 是 1.0x 原生模式；点选 `1920 × 1280（默认）`
  后菜单栏、Dock 与窗口文字明显放大，重启（含换装最终 v0.4.1 后再次启动）仍保持放大。证据截图：
  `research/device_now_displays.png`（放大前列表）、`research/device_hidpi.png`（切换后）、
  `research/v041_final_apple.png`（最终版放大后的 Apple 账户登录页）、
  `research/auth_appstore3.png`（兼容引擎下 App Store 正常内容）。
- **边界**：兼容引擎来自下游分支而非官方发布；缺少 Secure Enclave 隔离，实验版不保证账户会话持久、下载或支付功能。
- **发布**：tag `v0.4.1` → `70a3f25`，GitHub prerelease id `497527446`；发布资产 APK、构建用引擎快照和校验文件的 GitHub digest 与本地 SHA-256 一致。

## 0.4.2 macOS 账户兼容引擎升级到 Orbit 1.46（2026-12-26 凌晨）

- **升级内容**：`libikernel.so`、`libfwprep.so` 从下游 `enoootina/iDroid` `Orbit-1.36` 换为 `Orbit-1.46`（提交 `ef1b39e5a4d042cd524f1823180c2587aef50417`）。包含：`fwprep: retain the stock macOS iCloud Drive agent on demand`（保留 `bird`）；修复账户服务时保留已有 Mach 服务归属；上游 #4766 DNS 解析器发现与 #4767 Mach voucher 传输的适配；登录会话用户名、目录游标与触摸拖动等 macOS 修复。其余官方 v0.12.0 库与资源保持字节一致。
- **构建**：目标改为固定快照 `SlatePort-engine-orbit-1.46.apk`（SHA-256 `05117069054d5c01a1c43fea29234c23d5b363111b8919cb93fb891645d21c17`）。稳定版连续两次构建 SHA-256 应为 `ec429092430a40e2ef6fecafb2639c6c44e2487e521837f1e5c67f3cb88b9591`（35,143,567 字节）；73 项 JVM 用例与 APK 结构/通知/JNI/原生库来源检查通过。
- **Y900 13 实测**：`adb install -r` 从 v0.4.1 覆盖到试验版 v0.4.2/402 保留数据；启动 macOS 进入登录页，使用本地 `darwin` 账户登录成功；1920×1280 HiDPI 放大保持；App Store 自动恢复并正常显示探索页推荐内容。截图 `research/v042_boot1.png`、`research/v042_desktop1.png`。**真实 Apple ID 登录、iCloud Drive 同步、购买/下载安装仍待用户在晚些时候登录后验证**。
- **发布**：tag `v0.4.2` → `25d9929`，GitHub prerelease id `497549464`；发布资产 APK、构建用引擎快照和校验文件的 GitHub digest 与本地 SHA-256 一致。

## 0.4.3 启动页 HiDPI 引导与布局优化（2026-12-26）

- **实现**：提交 `153b13e`（基于 48600f9，仅改 `app/SlateActivity.java`，+61/-17），合并提交 `842a056`。
- **内容**：① 桌面档 ≥3200 px（含原生 4K）时在桌面显示区域显示薄荷色半透明 HiDPI 提示卡：「选 1920×1280（默认），界面放大 2×，画面依然清晰。4K 下更大字号可选 1500×1000 或 1350×900。」非高分档隐藏；② 启动页留白、标题层级优化，状态标签「本机环境已就绪」加半透明底；③ 宽屏标题栏导航保持一行，窄屏/大字体（screenWidthDp < 420×fontScale）导航自动另起一行；④ 文案把「已用」明确为「应用已用」。
- **构建**：`VERSION=0.4.3`、versionCode 403；NOTICE/README/AGENTS 同步。连续两次构建 SHA-256 `4a077e08bfb5d23e824bacae24531e77128cfbb52db1ca8234747ff05f187075`（35,143,567 字节）；73 项 JVM、APK 结构/通知/JNI/原生库来源检查通过。
- **Y900 13 实机验收**：覆盖安装 v0.4.3/403 成功；启动页 3840×2560 布局完整，桌面显示区显示「原生像素 3840 × 2560 px，更改后重启 macOS 生效。」与 HiDPI 提示卡三行文字完整、不溢出、风格统一；截图 `research/v043_launcher.png`（缩略 `v043_launcher_small.png`）、UI 树另存 `uiautomator` 输出。底部旧版提示「系统内仅支持本地账户…」已过时，在后续 0.4.4 中修正。
- **发布与设备状态**：已发布 tag `v0.4.3` → `a73bfb0`（GitHub prerelease id `497555569`，APK digest 与本地一致）。最终版已覆盖安装到 Y900；启动 macOS 并本地登录成功，1920×1280 HiDPI 保持，App Store 自动恢复并加载探索页（截图 `research/v043_desktop.png`），停在 Apple 账户输入页等待真实账号验证。
- **Apple 账户登录链路探测（00:38，未使用真实账号）**：在 v0.4.3 的 macOS「系统设置 → Apple 账户」输入非真实保留域名地址 `slateport.probe.20261226@example.com`，点击「继续」约 10 秒后，界面从邮箱输入页推进到「密码」输入框并显示可用「继续」按钮（截图 `research/v043_probe_typed.png`、`research/v043_probe_result1.png`）。没有输入任何密码或真实凭据，随后切走再返回 Apple 账户清空了测试邮件。结论：当前兼容引擎可完成账户标识第一阶段并进入密码步骤；这不等于真实账号验证/2FA/iCloud 会话可用，仍需真实账户登录验证。另活动监视器截图 `research/v043_settings_front.png` 显示 `akd`、`cloudd`、`trustd` 等进程已在运行。

## 0.4.4 使用说明重做与 Apple 账户指引完善（2026-12-26）

- **实现**：提交 `8330c3f`（仅改 `app/SlateActivity.java` +50/-9），合并提交 `8c79acd`，VERSION 升至 0.4.4/404。
- **改动**：① `help()` 从系统默认灰底 AlertDialog 改为自绘深色圆角 `Dialog` + `ScrollView`，有标题「使用说明」与薄荷绿「关闭」；新增「Apple 账户（实验）」卡片：macOS「系统设置 → 登录 Apple 账户」或 App Store 左下角「登录」，原生 4K 选 1920×1280（默认），实测可开登录页与商店首页，真实账户/iCloud/购买下载待验证，桃色文字提醒自行决定重要凭据，并链接 `docs/NOTES.md`；保留本地登录说明、项目主页、iCloud 网页版链接。② 页脚改为「本地登录可用，Apple 账户和 App Store 兼容功能仍在实验中，验证范围有限。」③ 首次安装提示「勿输入 Apple 账户」改为「Apple 账户为实验功能，详情见『使用说明』」。
- **验证**：最终 main 连续两次构建 SHA-256 `719707a24e7ed2b11b8c6d1a760c7bb46637125a9ded6d3985b6690328fb5b64`（35,143,567 字节），73 项 JVM 与 APK 结构/通知/JNI/原生库检查通过。
- **发布与实机验收**：v0.4.4 提交 `1af4ec5`、tag `v0.4.4`、Release id `497573653`（APK digest 已核对）。最终 v0.4.5 直接 `adb install -r` 到 Y900 后启动：页脚已显示「本地登录可用，Apple 账户和 App Store 兼容功能仍在实验中，验证范围有限。」；点右上「使用说明」弹出深色圆角面板，标题/关闭、「本地登录」、薄荷标题的「Apple 账户（实验）」卡片（含桃色待验证提示与查看记录链接）、「本地环境与存储」、底部「项目主页 ↗ / iCloud 网页版 ↗」全部清楚可见、无重复标题、无溢出，风格与启动页一致，验收通过。截图 `research/v045_launcher.png`、`research/v045_help.png`。

## 0.4.5 自动更新重试与纯文本更新说明（2026-12-26 凌晨）

- **真实 OTA 测试暴露 Bug**：设备原装 v0.4.3/403，v0.4.4 发布后从控制台检查更新成功显示 `found v0.4.4 (SlatePort-v0.4.4.apk)`，点击「下载并安装」正确跳转 `ManageAppExternalSourcesActivity`；允许未知来源后返回，`DownloadManager [129]` 于 01:52:25 开始，01:52:30 因 GitHub 连接 `unexpected end of stream` 报 `HTTP_DATA_ERROR`，进入 `WAITING_TO_RETRY` 并重排 Job，但系统日志 `Job didn't exist in JobStore`，之后 1 分多钟无重试、目录 0 字节。旧 `SlateUpdater.poll` 对非 SUCCESS/非 FAILED 状态只无限轮询；同时旧弹窗把 Markdown `#`、`**`、反引号原样显示，影响阅读。
- **实现（`app/SlateUpdater.java`）**：① `download()` 持久化 URL/资源名/显示名/页面并记录尝试次数与最后进度时间；② `poll()` 读取已下载字节，有进度刷新时间；状态 `STATUS_PAUSED` 8 秒无进展、`STATUS_PENDING` 15 秒、其他非成功状态 30 秒无进展，或状态直接 FAILED/行丢失时调用 `retryDownload()`；移除旧任务、清理残留文件后延迟重新入队，最多 24 次，记录 `SlatePortUpdate: download started id=… attempt=N`、`download retry N after …`、`download verified and installer opened for …`；③ `onResume()` 自动续接没有 download_id 但元数据尚在的中断任务；④ 成功后仍校验 GitHub digest 的 SHA-256 才打开安装器；⑤ `plainNotes()` 去掉 H1/Markdown 标记、列表转「• 」、链接保留文字，弹窗按纯文本显示。更新弹窗仍为系统默认样式，后续版本再重做视觉。
- **验证**：最终 main 连续两次构建 SHA-256 `45659a0e22b6526d780efd97494eb87f912b94288411156b0147b3b13e95d0cd`（35,143,567 字节）；73 项 JVM 与 APK 结构/通知/JNI/原生库检查通过。真机更新验证见发布后记录。

## 0.4.6 深色更新弹窗（2026-12-26）

- **实现**：提交 `fd2d83e`（基于 7f056b2，仅改 `app/SlateUpdater.java` +129/-6），合并提交 `05355b5`。仅替换 `offer(Activity, Release)` 的呈现并新增 `dp/rounded/updateButton` 私有 helper；`download/retryDownload/poll/onResume/plainNotes`、prefs 键、下载 URL 校验与 SHA-256 校验全部保留。
- **界面**：`Dialog(Theme_Material_Dialog_NoActionBar)` 深色圆角背景 `BG` 半径24dp；标题「SlatePort 更新」；版本对比「当前版本 X → vX」中新版本薄荷绿加粗放大1.5×；正文纯文本更新说明置于 `CARD` 圆角18dp 卡片，15sp/行距；ScrollView 高度上限420dp，标题/正文可滚动，底部「稍后」「下载并安装」按钮固定；主按钮薄荷绿底 `INK`字、次按钮 `CARD`底 `MUTED`字，带 Ripple；最大宽度520dp，窄屏边距自适应。实际呈现由真机截图验收。
- **验证**：最终 main 连续两次构建 SHA-256 `4dea45152043ec54b9f9183b0944aec584bf9f1ad0d1a3f8543abfbb9f911110`（35,147,663 字节），73项 JVM 与 APK 结构/通知/JNI/原生库检查通过。自动更新真实升级测试见下条。

## 0.4.7 自动更新旧任务清理（2026-12-26 凌晨）

- **真机发现**：直装 v0.4.5 修复版后，设备上仍残留旧 v0.4.3 的 `pending`（用户允许未知来源前点了 v0.4.4 更新）。新版 `onResume()` 未比较版本，启动时把旧 pending 当成需要续传的任务，DownloadManager 又创建后台下载写 `SlatePort-v0.4.4.apk`；随后手动检查 v0.4.6 启动的 id131、id132 均因旧任务占用显示 `status=2 bytes=0`，被新 watchdog 在30秒后连续重试，直到 `am force-stop com.android.providers.downloads` 清除旧 provider 任务，id133 才正确创建 `SlatePort-v0.4.6.apk`。
- **修复**：`onResume()` 取当前 `versionName` 数值；`pending` 或持久化的 `currentDownload()` 若其 tag 版本 ≤ 已安装版本，只清除记录而不下载；只有更新版本才在权限允许时启动/续传。`clearDownload()` 只清 SlatePort prefs，不删除外部文件；旧孤儿文件不再被新请求复用（`download()` 会删同名目标）。
- **验证**：main 连续两次构建 SHA-256 `3ffbdb1cff6f3fedd81d4d5f7d67a89595a5ee7713bc2fdd2e31f02b1404a355`（35,147,663 字节），73 项 JVM 与 APK 结构/通知/JNI/原生库检查通过。真机结果见发布后记录。

## v0.4.5 → v0.4.6 真机自动更新完整记录（2026-12-26 02:16–02:25）
- 设备运行最终 v0.4.5/405，启动后由控制台手动检查，日志 `found v0.4.6 (SlatePort-v0.4.6.apk)`。系统权限已允许，`SlatePortUpdate: download started id=131 attempt=1`。旧 v0.4.3 留下的 orphan pending 仍在写 `SlatePort-v0.4.4.apk`，使 id131/132 排队 `status=2 bytes=0`；新 watchdog 分别30秒日志 `download retry 1 after status=2 bytes=0 no progress for 30102ms`→`download started id=132 attempt=2`，`retry 2 after …30180ms`→`id=133 attempt=3`。这不是网络断线导致，但验证了重试/重新入队/尝试计数真实生效。
- 清除遗留 provider（`am force-stop com.android.providers.downloads`）后，id133 于02:17:52启动并正确创建 `SlatePort-v0.4.6.apk`；真实字节从02:18的2.5MB、02:20的12.9MB、02:21的20.9MB、02:23的31.5MB增长到02:24完成（约100KB/s）。02:24:03日志 `SlatePortUpdate: download verified and installer opened for v0.4.6`，顶部变为 `com.android.packageinstaller/.PackageInstallerActivityExtra`。
- ZUI 安装器显示「SlatePort(0.4.6)将替换当前版本，会保存所有以前的用户数据。」第一次点「直接安装」进入「未申请新的权限」确认页，第二次点「直接安装」后 `InstallInstallingExtra`，最终 `InstallSuccessExtra`。`dumpsys package`：versionCode=406、versionName=0.4.6、lastUpdateTime=2026-12-26 02:25:00。截图 `research/v046_installed.png`。点「打开」启动新版本，自动检查日志 `found v0.4.7`，说明安装后进程重启与新版本生效。**结论：真实发现→DownloadManager下载→重试→SHA-256校验→系统安装器两次确认→覆盖升级→新版本启动，全链路打通（无卸载、数据保留）。** 发现旧 pending 残留根因，已在 v0.4.7代码修复，待下一版真机验证该修复。
- **v0.4.7 候选撤回**：首次启用新版深色弹窗（`research/v047_dark_update.png`）时，标题/版本绿色高亮/说明卡片正常，但底部「稍后」「下载并安装」两个Button高度仅1px（uiautomator bounds `[1330,1821][1740,1822]`、`[1770,1821][2510,1822]`），文字不可见，主按钮背景也看不到。该构建未对外保留：已删除 GitHub Release `497600416`、远端/本地 tag `v0.4.7`，随后以修复后的新版本号重新发布。v0.4.6（旧系统弹窗，功能正常）保持最高可用预发布。

## 0.4.9 深色更新弹窗按钮修复与最终发布候选（2026-12-26 凌晨）

- **v0.4.7 候选撤回**：实机发现新版深色弹窗底部按钮高度1px不可见，已删除 GitHub Release `497600416`、远端/本地 tag `v0.4.7`。该版本不对外提供。
- **修复**：在 `SlateUpdater.offer()` 把底部按钮 LayoutParams 高度由 `MATCH_PARENT` 改为固定 `dp(50)`（actionHeight），保留深色圆角、薄荷绿标题与卡片视觉。另在 `plainNotes()` 过滤含64位十六进制摘要的行及「下载/校验值」小标题，弹窗不再出现跨行乱码似的长哈希，校验仍由安装前 SHA-256 强制完成。包含 v0.4.7 加入的 `onResume()` 旧 pending/中断任务版本比较清理。v0.4.8/408 作为内部真机验收版本（未发布 GitHub Release）；最终对外版本为 v0.4.9/409。
- **验证**：最终 main 连续两次构建 SHA-256 `2fdbc111f16f1fd91428d6a3fdcac6b125fc9acb0f74d638a7b954629e54698a`（35,147,663 字节），73 项 JVM 与 APK 结构/通知/JNI/原生库检查通过。
- **真机验收与 OTA**：把内部候选 v0.4.8/408 直接安装到 Y900（kill 旧进程但保留数据），启动后自动检查 `already latest 0.4.8`。v0.4.9 GitHub prerelease id `497607342` 创建后控制台手动检查：`found v0.4.9 (SlatePort-v0.4.9.apk)`。实机截图 `research/v049_dark_dialog_fixed.png`：深色圆角面板、标题「SlatePort 更新」、「当前版本 0.4.8 → v0.4.9」绿色高亮、说明卡片可滚动、底部两按钮文字与薄荷绿底色清楚可见；uiautomator 实测 `稍后 [1330,1795][1740,1920]`、`下载并安装 [1770,1795][2510,1920]`（高125px=50dp），均可点击。说明较长时内容在滚动区底部自然截断，可上滑阅读，不影响按钮。
- 点击薄荷绿「下载并安装」：`download started id=134 attempt=1`，正确创建 `SlatePort-v0.4.9.apk`，进度从02:32:51启动到02:33:47完成约56秒，全程无 retry（网络此次正常）；日志 `download verified and installer opened for v0.4.9`，ZUI 安装器 `SlatePort(0.4.9)将替换当前版本，会保存所有以前的用户数据。` 两次确认后，Google Play 保护机制弹出「建议进行应用扫描」，选择「扫描应用」后结果「此应用看起来很安全」，点「安装」→ `InstallSuccessExtra`。`dumpsys package`：versionCode=409、versionName=0.4.9、lastUpdateTime=2026-12-26 02:35:31。点打开后日志 `already latest 0.4.9`，随后启动 macOS、本地 darwin 登录成功，设备最终停留在 v0.4.9 的 Apple 账户登录页（`research/v049_apple_final.png`）。**自动更新：发现→可信下载→SHA-256校验→系统安装器→覆盖升级→新版本启动，完整通过；重试分支在同日 v0.4.5→v0.4.6 过程中已真机触发验证。** 真实 Apple ID 仍未登录，留待真实凭据验证。

## 0.5.1 更新弹窗可访问性与旧安装包清理（2026-12-26 凌晨）

- **按钮高度自适应**：提交 `c162541` 将按钮改用 `WRAP_CONTENT`（保留 minHeight 50dp/padding 可随大字体文档增高）、`actions.setBaselineAligned(false)`、去掉中间占位 View 改用 `setMarginStart(dp(12))`；说明 TextView 设 `BREAK_STRATEGY_SIMPLE` 与 `HYPHENATION_FREQUENCY_NONE`，改善长说明与英文摘要断行。与摘要过滤及固定高度热修整合后进入 v0.5.0 内部候选。
- **旧包清理**：`SlateUpdater.pruneOldPackages(dir, keep)` 只遍历应用私有外部下载目录，删除以 `SlatePort-` 开头且 `.apk` 结尾的旧文件；`download()` 保留当前目标，`onResume()` 在没有活动下载且没有待续传元数据时清理全部旧包并记录 `removed old update package …`。v0.5.0 内部候选（versionCode500）在 Y900 实机首次启动日志：`removed old update package SlatePort-v0.4.4.apk`、`…v0.4.6.apk`、`…v0.4.9.apk`，随后目录为空，`already latest 0.5.0`，清理真机验证通过。
- **弹窗说明过滤**：`plainNotes()` 在遇到 Markdown 「下载」或「校验值」小标题时停止收集后续行，更新弹窗仅显示更新内容；`v0.5.1` 发布说明据此不再包含尾部下载说明。
- **验证**：最终 main 连续两次构建 SHA-256 `b3a72b6ed83e115ee1d01f25c22cdbf736b68fe9ab497bb31edf4969960eb54f`（35,147,663 字节），73项 JVM 与 APK结构/通知/JNI/原生库检查通过。
- **发布与真机验收**：v0.5.0 内部候选（code500）直接安装后日志确实删除 `SlatePort-v0.4.4.apk`、`v0.4.6.apk`、`v0.4.9.apk` 三个旧包，目录清空。发布 v0.5.1 提交 `617a36a`、tag `v0.5.1`、GitHub prerelease id `497619728`（APK digest `sha256:b3a72b6e…eb54f`，SHA256SUMS 已核对）。设备 v0.5.0 控制台检查 `found v0.5.1` 后实机截图 `research/v051_dialog.png`：深色圆角弹窗、绿色 v0.5.1、说明完整无截断，`WRAP_CONTENT` 自适应方案的「稍后」「下载并安装」两按钮 uiautomator 实际高度125px、文字与薄荷绿底色清楚（按钮 bounds `[1330,1759][1740,1884]`、`[1770,1759][2510,1884]`），实机验收通过。点击薄荷绿按钮：`download started id=135 attempt=1`，02:48:30启动→02:48:49 `download verified and installer opened for v0.5.1`（约19秒无重试）；ZUI两次确认→Play Protect扫描「此应用看起来很安全」→安装完成；02:50:08更新，`versionCode=501, versionName=0.5.1`。点打开后日志 `removed old update package SlatePort-v0.5.1.apk`、`already latest 0.5.1`，私有下载目录为空。随后启动macOS、本地darwin登录成功，设备停 v0.5.1 Apple 账户登录页 `research/v051_apple_ready.png`。真实 Apple ID 仍未登录，待真实凭据验证。

## ChatGPT Mac 版

在 SlatePort 0.2.0、macOS 27.2.1（26B131）上测试了两个 Apple Silicon 客户端。两版主程序均为 Mach-O ARM64。测试中只更换了客户端版本，沿用原有 macOS 环境和 SlatePort 运行库。

| ChatGPT 版本 | 实机结果 |
| --- | --- |
| 1.2026.183 | 启动后进程退出，直接运行主程序时终端报告 `trace trap`。具体触发原因待确认。 |
| 26.1218.51550（48034） | 从应用程序目录打开后显示登录页。退出客户端，再通过应用名打开，也能显示登录页。 |

### 安装与核对

1. 获取 OpenAI 发布的 Apple Silicon 安装包。本次测试使用 [OpenAI CDN 上的 26.1218.51550 ZIP](https://persistent.oaistatic.com/codex-app-prod/ChatGPT-darwin-arm64-26.1218.51550.zip)。[官方下载说明](https://help.openai.com/en/articles/9275200-downloading-the-chatgpt-macos-app)和 [Homebrew 版本索引](https://formulae.brew.sh/api/cask/chatgpt.json)会随版本更新。
2. 把 ZIP 放入 Mac 用户的下载目录。可在安卓文件管理器中选择 SlatePort 提供的 Mac 下载目录。以下示例假定文件名为 `ChatGPT-48034.zip`。在 Mac 终端运行 `shasum -a 256 ~/Downloads/ChatGPT-48034.zip`。本次构建的文件大小为 746,947,955 字节，SHA-256 为 `c8dac12ed4fc2bfb8cb8c4cffde6069229f1a1e70ec3d6f550afd621dc13299b`。其他版本需匹配各自的校验值。
3. 使用空目录解包，保留框架的符号链接和可执行权限。示例命令为 `ditto -x -k ~/Downloads/ChatGPT-48034.zip ~/Downloads/SlatePort-ChatGPT-48034`。
4. 退出旧客户端。如已安装旧版，先将其移出「应用程序」并留作备份。本次测试将旧应用保存在 `~/Downloads/ChatGPT-1.2026.183-backup.app`。将解包得到的 `ChatGPT.app` 移到 `/Applications`，再从访达打开。
5. 用 `file /Applications/ChatGPT.app/Contents/MacOS/ChatGPT` 核对主程序架构，用 `defaults read /Applications/ChatGPT.app/Contents/Info CFBundleVersion` 核对构建号。此版本的应用标识为 `com.openai.codex`，显示名称为 ChatGPT。

### 验证边界

本次验证覆盖启动和重新打开。点击登录后客户端会调用浏览器，服务可用性取决于设备当前网络和[支持的国家和地区](https://help.openai.com/en/articles/7947663-chatgpt-supported-countries)。尚未验证账户登录、发送消息和长时间运行。此客户端单独安装，SlatePort 的 APK 不含 ChatGPT。

## 存储和权限

空间预算使用应用 UID 的数据占用量，配合所在卷的剩余空间。Android 可能延迟更新统计。未测出用量时停止新下载。DMG 导入要求可用余量至少是文件的两倍，该估算不保证解包成功。公共下载目录的完整镜像单独计费和占用空间，应用不会自动安装它。

首次启动只需要本地向导。摄像头、麦克风、通知和其他硬件桥接能力沿用上游的可选权限。根据需要逐一授权。请勿公开上传设备日志、固件、账户数据或密钥。不要将敏感文件留在测试环境。

## 发布者注意

本地测试包使用随机生成的测试密钥。不要将该密钥用于生产签名。发布修改过的版本需继续遵守 GPL 及相关依赖许可，附上对应源码和版权说明，使用自己的应用名称、图标和包名。

## 0.5.2 会话返回与显示诊断

基线为提交 `35a4fca`。联想 Y900 13（TB522FU，Android 17）原安装包与 GitHub 预发布版 v0.5.1/501 的 SHA-256 一致。通过 ADB 同签名覆盖升级，保留原有本地 macOS、3840×2560 来宾设置和浮层偏好。测试前确认本地账户可登录，等待桌面和开机应用加载完成。

### 实机结果

- **显示桌面**。顶部控制栏新增「显示桌面」。多个应用窗口挡住桌面时，点一次发送 F11 移开窗口，再点一次恢复。Y900 上两次触控的来宾进程和会话均保持。未更改登录项或退出应用，实际快捷键行为取决于 macOS 键盘设置。
- **会话往返**。v0.5.1 的 `CLEAR_TOP` 会移除会话界面，三轮返回启动页再进入都产生新 `MainActivity`。v0.5.2 用 `REORDER_TO_FRONT` 复用已有界面。最终包从控制台回启动页后再进入，控制栏已收起，按一次 Android 返回即可回启动页。连续三轮记录的两个 Activity 和来宾 PID 都保持不变。Android 仍管理后台 Surface 和进程生命周期。
- **控制台**。会话中的「显示连接状态」在打开和手动刷新时读取。实机显示已连接、3840×2560、GPU 图层和最高请求 144 Hz，当时 Android 活动模式为 120 Hz。断连后留存的画面标为缓存。切页动画时长 150 ms，切页与退出时取消旧动画。自绘图标明确设置尺寸，复测关闭、返回启动页和重启图标均可见。大字号、系统禁用动画和实体键盘未单独实测。

### Android 宿主界面绘制

同一台平板，图形驱动与刷新率均使用自动，打开性能浮层，在 4K 桌面的系统设置前台静置。每轮用 `dumpsys gfxinfo io.github.jbp201.slateport reset` 清空统计，约 15 秒后读取 `Total frames rendered` 和 `Janky frames`。

| 版本 | 三轮 Android 绘制数 | 中位数 | 三轮卡顿帧 |
| --- | --- | --- | --- |
| v0.5.1 | 25、15、15 | 15 | 0、0、0 |
| v0.5.2 | 12、12、12 | 12 | 0、0、0 |

浮层保留每秒采样，仅在文字变化时更新 TextView。上述短时样本的绘制次数中位数下降 20%。来宾的后台窗口和即时帧率会影响浮层读数。该测试不衡量来宾 FPS、整机功耗或长时间发热。

### 构建

Windows 最终测试包 `io.github.jbp201.slateport`，v0.5.2/502，35,151,759 字节。安装包和设备上的 APK 均为 SHA-256 `06124c5a84b7cbe50b3e9ff5429c0c3d10c010a1f042101e08e658263bc3375c`。v2/v3 签名与旧版证书比对、16 KiB 对齐、28 个源码替换锚点与 JNI 桥检查通过。真机走 ADB 覆盖安装，未验证本版在线更新。

## 0.6.0 既有桌面回归与磁盘服务（2026-12-26）

在同一台 Y900 13（TB522FU，Android 17）从 0.5.2/502 同签名覆盖安装 0.6.0/600，原有 macOS 27.2.1（26B131）可以本地登录。此轮界面定稿包共 29,822,863 字节，APK 与设备安装文件的 SHA-256 均为 `5e5a1339ceae3c8faa5e35d66bb19e05e1bf91934660f9abb817d2fd2dd060cc`。v2/v3 签名和 16 KiB 对齐检查通过。

### 4K 桌面静置

两版都在 3840×2560 桌面、开机应用加载完成且系统设置位于前台时连续采样。用 `tools/y900_cpu.py` 计算每轮匹配进程的 `TIME+` 增量占实测间隔的比例，以一个 CPU 核心为 100%。0.5.2 每轮 10.09–10.11 秒，0.6.0 每轮 10.13–10.16 秒。

| 进程组 | 0.5.2 三轮 | 0.5.2 中位数 | 0.6.0 三轮 | 0.6.0 中位数 |
| --- | --- | ---: | --- | ---: |
| Android 宿主 | 0.79%、0.89%、0.69% | 0.79% | 0.39%、0.39%、0.30% | 0.39% |
| 来宾 libikernel.so | 115.50%、117.58%、113.82% | 115.50% | 8.17%、7.90%、6.50% | 7.90% |
| GPU libgpuhost.so | 15.76%、17.21%、16.13% | 16.13% | 1.08%、0.59%、0.49% | 0.59% |
| 三组合计 | 132.05%、135.68%、130.65% | 132.05% | 9.64%、8.89%、7.28% | 8.89% |
| 来宾中的 storagekitd | 60.28%、61.51%、59.29% | 60.28% | 0.00%、0.00%、0.00% | 0.00% |
| 来宾中的 diskarbitration | 34.00%、34.22%、33.95% | 34.00% | 0.00%、0.00%、0.00% | 0.00% |

两项磁盘服务每轮都有匹配进程，单核占用合计中位数从 94.28% 降至计时精度内的 0.00%。系统报告的名称为 `diskarbitration`，未另见 `diskarbitrationd`。两项已计入来宾。每轮匹配的宿主、来宾、GPU 进程数分别为旧版 1、244、1 和新版 1、187、1，后台进程集合有差异，不能把总占用的全部变化归因于 APFS 修正。

本轮界面定稿包与三轮采样包仅 DEX 和签名元数据变化，两份原生库逐字节一致。定稿包同场景复测 10.17 秒，匹配 1、188、1 个进程，两项磁盘服务的累计 CPU 时间仍未增加。

### 界面、会话与输入

- 横屏启动页标题、设备栏和功能按钮完整。空闲时显示「下次启动生效」，运行中显示当前桌面 3840×2560、400 ppi 和「更改后重启 macOS 生效」。版本详情能区分当前系统与 Apple 目录中的 27.3.1（26C91），此轮未下载或安装新系统。
- 连续三次 Android 返回启动页再点「返回桌面」，两个 Activity 实例和宿主、来宾主进程、GPU 进程均保持。经会话控制台返回启动页后再进入，顶部控制栏已收起。
- 控制台的「性能与资源」显示自动刷新率和自动驱动。会话内「显示连接状态」重新读取后仍为已连接、3840×2560、GPU 图层，来宾最高请求 144 Hz，Android 当时的活动模式为 120 Hz。
- 通过 ADB 注入触控，窗口栏可在系统设置与活动监视器之间切换，进入及退出任务总览，隐藏系统设置，在活动监视器主窗口与关于窗口之间往返。「显示桌面」可移开和恢复窗口。启动页识别出触屏、键盘和触控板，当前选择直接触屏，未验证实体键盘按键或触控板手势。

### 单包的隔离系统准备尝试与回退

后续接线把可选 26C91 准备放入同一个 0.6.0/600 包，保留 26B131 默认目标、应用 ID 与原签名。首次双系统测试包为 29,835,151 字节，构建与设备安装文件 SHA-256 均为 `6647c1cbcdeb5f23d394343e577328c0fbf8bb0bfbe0ac24434b20ca2b79d175`。同签名覆盖安装、v2/v3 验签、16 KiB 对齐、73 项 JVM 用例、APK 结构、NOTICE、JNI 与库来源检查通过。用全新临时构建目录及 Go 缓存独立重编后，两个原生库与 APK 中对应文件逐字节一致。

在应用内切到独立目标后，向导从 Apple 官方目录下载所需四个组件，完成文件校验并进入系统解包。安装命令使用 MacBookAir10,1、26C91，并把暂存根放在该系统自己的目录。随后在准备共享缓存阶段停止，正文为 `dyld_shared_cache_arm64e.01` 的 QuartzCore 指令校验不匹配。当前原生运行时的缓存 UUID 对照表没有此系统缓存，未放宽校验、未重试，也未清理四个组件或未完成暂存。启动、首次登录与桌面兼容性因此仍未验证。

随后选择「返回原系统」后，启动页显示原系统 macOS 27.2.1（26B131），再次进入后确认登录完成，Dock 与 Finder 运行，桌面保持 3840×2560。应用空间预算从下载前临时的 100 GiB 恢复为 96 GiB；切换过程中没有更改或覆盖原系统目录。之后一次 10.14 秒静置样本为宿主 0.10%、来宾 4.63%、GPU 0.00%，匹配进程数为 1、180、1；来宾中的 storagekitd 和 diskarbitration 都匹配到进程，两者累计 CPU 时间未增长。

补齐版本匹配检查后，在独立工作区构建最终测试包。APK 和 Y900 安装文件的 SHA-256 均为 `1f61958f49eeeeba5034bc40368c67b2737ba84d39428814132b0e70b84589c9`。同签名覆盖后，26C91 仍显示「安装未完成，暂存已保留」。应用内只读按钮从 OS cryptex 的主缓存头读出 UUID `b24f50e5a1503af684dfd76c8ae3be44`。公开上游未找到该 UUID 的已验证适配，保留下载和暂存，未再次运行 26C91 安装。切回 26B131 后再次正常登录，确认 Finder 和 Dock 运行，应用预算保持 96 GiB。

## 0.9.0 桌面显示配置接线（本地分支，尚未实机验证）

- `MacResolutionCap` 成为启动页与 macOS Settings 共用的配置来源，并继续按 build 使用 `mac_local_max_width` 与 `mac_local_max_width.26C91`。启动时不再把自适应选择写成一档固定宽度。
- 首次读取时分别迁移旧 `slate` 偏好中的 `resolution` 或 `mode`。若旧启动页配置存在，它优先成为新配置，保留 `AUTO` 的温度、电量自适应语义；没有旧启动页值时保留已有 cap。每个 build 只迁移一次，原偏好不删除。
- `AUTO` 的有效宽度由 `Plan.resolution` 计算。Settings 和启动页均显示该有效宽度，启动页及启动确认继续复用 `Kernel.effectiveMacPanelSpec`，所以 `MacDesktopPrefs` 与 `ikernel.args` 中最后一个有效 `--panel` 的结果进入下次启动显示值。
- 启动页提供现有自适应档和十个明确宽度档，并允许分别保存、确认恢复当前系统的自定义档。取消保存或恢复不写入选择；恢复只改选中 build 的 cap。
- 此改动重放到累计 `0.8.0` 源码候选 `ddb69fa` 上，保留其单选档位、双按钮入口、窄屏堆叠和动画。运行值仍由独立的「当前桌面」提示显示，下次值则取有效面板规格。
- 定向证据包括 73 项原有 JVM 用例、42 项显示配置用例、稳定版生成源码的完整 Java 编译，以及对实际 `BootStats.resolvePanelSpec` 的三个断言，覆盖最后有效 `--panel`、非法 PPI 保留原值和 guest 参数之后停止解析。完整编译有 18 条 Kotlin 注解枚举缺失的编译警告，命令返回成功。
- 未运行 Android 设备、未构建 APK，未验证 Y900 上的实际显示、重启和 Settings 交互。

## 0.10.0 来宾准备诊断与组件定向恢复（累计源码候选，未实机安装）

- 将 `dc123c0`、`8176234` 和 `b296598` 的三个阶段改动本地重放在 0.9.0 累计候选 `747330f8b046c00fff3907300d29c6afacaaa645` 上。累计 HEAD 是 0.9.0 显示配置基线；本分支提交分别为 `7f7d180`、`02f5b98` 和 `50980b0`。源码版本与 build metadata 更新为 0.10.0 / versionCode 1000，NOTICE、README、HANDOVER 和本文件同步，历史 0.9.0 记录保留。
- `tools/macos_profile.py diagnose` 只读分别检查 SystemVersion.plist、应用来宾身份文件、共享缓存头标识与 `sbin/launchd`。不从产品构建号或应用身份推断 `kern.osversion`、`kern.osproductversion` 或 `kern.version`。成功只代表文件层准备证据齐全，不声称来宾启动或运行时兼容。
- 用户明确继续准备 26C91 后，服务检查所有已完成目标成员和下载器侧车文件。只对确认为普通文件且尺寸或 CRC32 错误的成员进行定向移除，其余三个已验证组件、该成员 `.part` / 分块记录和 `root.new` 均不清理。目录、链接或其它非普通文件在检查阶段报出组件路径并保持不变；异常文本在 UI 完整下载状态分支前显示。
- 随后继续走原 `FirmwareDownload.run()`，保留按成员完成判断和 HTTP Range 分块续传；每个新成员仍需通过预期尺寸与 CRC32 后才发布。恢复仅由 26C91 分支调用，不触碰 26B131，不绕过原来的共享缓存兼容预检。
- 定向测试 `python -B tools/test.py` 通过 8 个 Python profile/接线用例、84 项 Plan/JVM 用例、19 项性能采样用例和 42 项显示 profile 用例。合成四成员样本验证 CRC 错误只移除一个坏成员、其余三个字节不变，并保留同项分块与系统暂存；另覆盖尺寸错误、已正确文件通过和目录冲突导致全体不变。
- 用只读 SHA-256 校验的公开 iDroid v0.12.0 源码归档执行完整 `build.overlay()`，在临时目录完成资源链接及生成源码编译。175 个应用/资源 Java 源与 7 个隐藏 API 源均由 `javac --release 8` 编译成功；出现 18 条上游 Kotlin 注解枚举缺失警告，命令返回 0。仅进行资源链接，没有运行 D8、生成完整 APK 或签名。
- 未在 Y900 安装、未操作设备、未触碰 IPSW 或私钥、未推送。26C91 缓存 UUID `b24f50e5a1503af684dfd76c8ae3be44` 仍无已验证专用配置，安装继续拒绝，26C91 启动和 Darwin 接口仍未验证。

## 0.11.0 运行恢复路由与更新轮询（后续公开版本）

- 将运行通知恢复和更新轮询两项改动按顺序重放到已验证的 0.10.0 源码 HEAD `44b1441986595e0c264a816f9811f4552bd85537`。累计源码候选包含此前 0.10.0 的来宾准备诊断、26C91 单组件定向恢复、显示预设、固件校验和性能浮层改动。
- `SlateUpdater` 以单一待执行回调监测当前 Activity；暂停时取消延迟任务，恢复时依照现有 metadata 重新查询或继续已保存的下载任务。未改变校验、重试和后台下载机制。
- `BackgroundService` 的会话通知使用 `NEW_TASK | CLEAR_TOP | SINGLE_TOP`。已有会话时移除位于其上的启动页并复用 `MainActivity`；没有已有会话时按正常冷启动打开会话。未改动 macOS 版本选择和切换语义。
- 版本 metadata 更新为 0.11.0 / versionCode 1100。此记录编写时该版本尚未公开；之后成为最新公开版本。Y900 上没有本版本的安装或运行结果。
- 验证：`python tools/test.py` 通过 8 项 macOS profile/接线 Python 测试、88 项 Plan/JVM 用例、19 项性能采样用例和 42 项显示配置用例；用固定公开 iDroid 源码归档执行 `build.overlay()`，并对生成 Java 源运行 `javac --release 8`。完整 APK 构建、Y900 测试和推送均未执行。

## 0.12.0 源码状态

当前源码版本为 0.12.0（versionCode 1200），Mac 目标仅为 27.2.1（26B131）。本次文档更新前没有整合测试或 Y900 安装结果；本次工作未构建 APK、未运行常规测试，也未操作平板。正式 APK 请从 GitHub [latest Release](https://github.com/jbp201/SlatePort/releases/latest) 获取。
