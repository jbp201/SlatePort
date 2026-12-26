# SlatePort 项目现状与验证基线

更新时间：2026-12-26。本文只记录项目事实、技术状态、已知问题和待验证项。

## 1. 一句话定位

SlatePort 是运行在 ARM64 Android 上的本地 macOS 环境，基于 tiann/iDroid v0.12.0，面向联想 Y900 13（TB522FU，Android 17，2560×3840 物理屏 / density 400）。它使用独立包名 `io.github.jbp201.slateport`、独立启动页与本地测试签名，不刷机、不 Root，应用内运行 macOS 27.2.1（26B131，MacBookAir10,1）用户空间。

## 2. 源码版本与已发布验证基线

- 源码版本为 `0.5.2`（versionCode `502`）。本地构建与真机验证见 [技术记录](NOTES.md#052-会话返回与显示诊断)。
- 已发布的对照安装包为 `dist/SlatePort-v0.5.1.apk`，versionName `0.5.1`，versionCode `501`，35,147,663 字节。
- SHA-256：`b3a72b6ed83e115ee1d01f25c22cdbf736b68fe9ab497bb31edf4969960eb54f`。连续两次构建一致。
- GitHub 预发布：`v0.5.1`，tag 指向提交 `617a36a`，Release id `497619728`。当前正式 Release 仍为 `v0.4.0`。
- 签名证书与历史版本相同，可直接覆盖升级；`.cache/local.p12` 是本地测试签名密钥，不提交、不外传。
- Y900 13 已从 v0.5.1/501 同签名覆盖安装到 v0.5.2/502，沿用本地 macOS 和原生 4K 设置。
- v0.5.1 发布验证时，已使用本地账户登录 macOS，确认 1920×1280 的 2.0× HiDPI 模式保持。观察范围包括 Apple 账户登录页。

## 3. 架构与构建

- `tools/build.py`：校验并读取固定来源的官方 v0.12.0 源码、官方 APK，以及账户兼容引擎快照
  `SlatePort-engine-orbit-1.46.apk`（SHA-256 `05117069054d5c01a1c43fea29234c23d5b363111b8919cb93fb891645d21c17`）。
  在 `build/` 下解包、改包名/资源/Java、编译 DEX、生成 JNI 桥并打包签名；输出到 `dist/`。
- 账户兼容构建只替换 `lib/arm64-v8a/libikernel.so` 与 `libfwprep.so`，其余原生库及支持资源来自官方 v0.12.0。
- 两个覆盖库来源：`enoootina/iDroid` 的 Orbit-1.46，提交 `ef1b39e5a4d042cd524f1823180c2587aef50417`（GPL-3.0-or-later）。完整参考树在 `research\orbit-146-source`。
- 自有 Java 主要在 `app/`：`Plan`、`SlateActivity`、`SlateConsole`、`SlateUpdater`、`SlateFlow`、`SpaceGuard`、`BootAnimation`、`CoastView`、`Catalog`、`ConnectivityTest`、`PenButtons`、`TabletInput`、`MacDefaults`。其余为上游源码经构建脚本改名与适配。
- 工具链：Python 3.10+、JDK 17、Android SDK Platform 37.0、Build Tools 36.1.0。当前开发机为 Windows，未安装 Android NDK、Go，未本地重编原生库。
- `tools/test.py` 运行 JVM 测试，核对 APK 结构、内嵌 NOTICE、JNI 桥和原生库来源哈希。`tools/build.py` 调用 `apksigner verify` 验证签名。

## 4. v0.5.2 功能基线

### 启动页与显示

- 桌面分辨率档位：自适应及 3840×2560、3360×2240、3200×2134、2880×1920、2560×1706、2400×1600、1920×1280、1600×1066、1440×960、1280×854。
- 3840×2560 是物理像素档，macOS 列表中该项为 1.0×，13 寸屏上界面很小。选择 `1920 × 1280（默认）` 为 2.0× HiDPI：背板仍为 3840×2560，界面放大一倍。已实机切换并在多次重启后保持。更大字号可选 1500×1000、1350×900。
- 高分辨率档（≥3200 px 宽）启动页显示 HiDPI 提示卡。
- 启动页为深色圆角布局；窄屏/大字体下右上导航自动换行。底部文案：「本地登录可用，Apple 账户和 App Store 兼容功能仍在实验中，验证范围有限。」
- 「使用说明」为深色圆角可滚动面板：本地登录、Apple 账户（实验）卡片、环境与存储、项目主页/iCloud 网页入口。账户卡片如实标注仅登录页与商店首页已实测，真实账户/iCloud/购买下载待验证。

### 会话内控制台

- 从 macOS 返回启动页时保留来宾和会话界面。启动页与顶部控制栏均可打开控制台。控制栏的「显示桌面」发送 F11，再点一次可恢复窗口。
- 会话控制台提供「返回启动页」和「显示连接状态」。后者按需读取最近画面、传输路径、来宾最高请求刷新率及 Android 显示模式。
- 两个入口都提供应用设置、性能与资源、检查更新、重启和关闭。确认关闭会直接结束来宾进程，未保存的工作可能丢失。
- 性能与资源：Android 总内存/可用/低内存阈值（动态共享，无固定上限）；刷新率自动/60/30；GPU 驱动自动/Turnip/PanVK/系统；性能浮层；`ikernel.args` 中的 `--p-cores WindowServer,WindowManager,Finder`、`--home-cores`（重启生效）。
- 空间预算 16–1024 GiB、4 GiB 步进；预算为安装/导入前检查，不是运行时硬上限。

### 自动更新

- 每次启动进程查询 GitHub Releases（包含 pre-release，排除 draft），取高于当前版本的最高版本；APK 资产必须是 `SlatePort-*.apk` 且来自本仓库 Release 下载地址。
- 首次点击安装且无「安装未知应用」权限时保存 pending 并跳系统授权页；返回后自动继续。
- DownloadManager 下载到应用私有外部下载目录；`SlateUpdater` 持久化 URL/版本/摘要/进度时间，每1秒轮询。
- 网络/任务异常：`STATUS_PAUSED` 8秒无进展、`STATUS_PENDING` 15秒、其他未成功状态30秒无进展，或 `STATUS_FAILED`/记录丢失时，移除旧任务并重新入队；最多24次，退避1–6秒。应用回前台会接续无 active id 的未完成任务。
- 只在任务版本高于已安装版本时续传；旧 pending 或中断记录直接丢弃，不会后台下载旧版本。
- 下载成功先核对 GitHub 资产摘要 `sha256:`，验证通过后拉起系统安装器；成功后清除临时元数据。
- 私有下载目录中以 `SlatePort-` 开头的旧 `.apk` 会在新下载前及无活动任务回到前台时清理。v0.5.0 真机日志确认删除旧 v0.4.4/v0.4.6/v0.4.9 三个文件。
- 更新弹窗：深色圆角 Dialog，标题「SlatePort 更新」，当前版本与目标版本对比（目标版本薄荷绿高亮），深色说明卡片可滚动；`plainNotes()` 去 Markdown 标记、省略64位十六进制校验行、遇「下载/校验值」标题即停止；底部「稍后」与薄荷绿「下载并安装」按钮采用 `WRAP_CONTENT`、最小高度50dp、大字体可换行增高并固定底部。
- 更新真实流程已实测：v0.4.5→v0.4.6、v0.4.8→v0.4.9、v0.5.0→v0.5.1 均完成发现版本→下载→校验→ZUI 安装器两次确认→（v0.4.9 起的更新出现 Google Play 保护机制扫描，结果「此应用看起来很安全」）→覆盖安装→新版本启动。v0.5.0→v0.5.1 下载约19秒。v0.4.5→v0.4.6 中 id131/id132 因遗留任务占用 `bytes=0` 被 watchdog 两次30秒重试；清掉旧 provider 任务后 id133 下载完成。

### 账户与商店兼容

- 官方 v0.12.0 会在 macOS 准备阶段移除一批 Apple 账户/AMS/商店作业，且 `ikernel` 未建模 macOS 用户钥匙串状态。Orbit-1.36 起提供软件 KeyStore 与按需账户服务；Orbit-1.46 进一步保留 iCloud Drive 代理 `bird`、保留账户修复期间的 Mach 服务归属，并同步 DNS 发现、Mach voucher、会话用户名、目录游标等更新。
- Y900 13 实测（v0.4.1 起持续复验到 v0.5.1）：
  - App Store 可接受欢迎页并加载「探索」推荐、应用卡片与文章详情，不再停在「无法连接」。
  - 系统设置 → Apple 账户显示「一个账户，尽享 Apple。」登录页。
  - 在 v0.4.3/v0.4.9 输入非真实保留域名测试地址 `slateport.probe.20261226@example.com` 并点继续，约10秒后进入密码输入框并出现可用「继续」按钮；未输入任何密码，随后切走再返回清空表单。该结果只证明第一阶段正常，不代表真实账号可通过验证。
- 未验证：真实 Apple ID 密码提交结果、双重认证、重启后的会话保持、iCloud 数据同步、App Store 真实账户显示、免费应用获取、购买/兑换码、下载完成、安装与启动、DRM 应用启动。
- 已知边界：没有 Secure Enclave 等价硬件隔离；FairPlay/DRM 相关守护进程未启用。即使登录成功，AMS 超时、Keychain/数据保护、下载阶段 XPC 或网络问题仍可能阻止完整流程。

## 5. 版本记录摘要

| 版本 | 状态 | 主要内容 |
| --- | --- | --- |
| v0.4.0 | 正式 Release | 控制台/性能面板、返回键/入口、重启关闭、GitHub 自动更新、预算扩大、新 UI |
| v0.4.1 | 预发布 | 首次叠加 Orbit-1.36 两库；App Store 可加载、账户登录页可用 |
| v0.4.2 | 预发布 | 两库升级 Orbit-1.46，保留 `bird`、Mach 归属、DNS/Mach voucher 等 |
| v0.4.3 | 预发布 | 启动页 HiDPI 提示、留白/状态标签、窄屏导航 |
| v0.4.4 | 预发布 | 深色使用说明、Apple 账户实验指引、移除过时文案 |
| v0.4.5 | 预发布 | 更新下载重试/续接、纯文本更新说明 |
| v0.4.6 | 预发布 | 深色圆角更新弹窗初版 |
| v0.4.7 | 已撤回 | 弹窗按钮高度1px不可见；Release 与 tag 已删除 |
| v0.4.8 | 内部候选 | 固定50dp按钮热修+过滤长摘要，未公开 |
| v0.4.9 | 预发布 | 深色弹窗按钮可见可点、去掉长摘要行、修正 v0.4.7 残留清理；实机真机 OTA 完整通过 |
| v0.5.0 | 内部候选 | 按钮 `WRAP_CONTENT`/margin/断行策略、旧安装包清理；未公开 |
| v0.5.1 | 预发布（最新） | 大字体自适应、弹窗只留更新内容、旧包清理实机验证、真机 OTA 通过 |
| v0.5.2 | 源码版本 | 快捷显示桌面、会话界面复用、浮层跳过重复文本更新、控制台过渡、显示连接诊断 |

详细测试数据与截图证据索引见 [docs/NOTES.md](docs/NOTES.md)。截图位于工作区 `research\`，不属于仓库。

## 6. 已知技术风险与待验证项

1. **真实 Apple 账户**：尚未验证真实 Apple ID 的密码提交、验证码流程与重启后会话保持。测试记录不得包含账户凭据。
2. **商店下载**：拿到账户后分别验证免费应用获取请求、下载开始、完成、安装、启动；与仅浏览目录区分。可参考 Orbit-1.46 `scripts/macos-store-*.sh` 的无 sudo 脱敏诊断思路，但这些脚本未打包进 SlatePort，也不能假设 OrbitCounts 在 macOS 可用。
3. **诊断采集**：应用侧日志在 `files/mac/ikernel.log`、`ikernel.previous.log`、`fwprep-job.log`。关注5分钟窗口内的 `NSURLErrorDomain`、XPC 4097/4099、`AMSErrorDomain` 计数及 `commerce`/`amsengagementd`/`appstoreagent` 注册域与网络可达性。不得导出账户标识或原始凭据相关消息。
4. **账户兼容研究结论**：见 `docs/research/2026-12-26-account-store-gaps.md`。其中 P0/P1 改进为待验证推断，不代表已定位真实故障。
5. **性能**：Y900 实测性能浮层刷新率/GPU 驱动切换可保存；长时间发热、续航、各 GPU 驱动差异未系统测量。当前硬件 Vulkan 路线保留。
6. **原生构建**：目前两个覆盖库来自下游预构建；Windows 本地无法重建。若需修改 kernel/fwprep，需要 NDK29/Go/CMake 及对应源码环境。
7. **外观观察到的事项**：多次覆盖安装/重启后 macOS 桌面背景有时为纯黑但窗口、Dock、App Store、系统设置正常；未确认是访客会话恢复、壁纸进程还是渲染问题，未列为已修复。

## 7. 参考文件

- [README.md](../README.md)：用户向简介、构建方式。
- [docs/NOTES.md](NOTES.md)：版本技术记录、哈希、真机验证。
- [docs/Y900-CHECKLIST.md](Y900-CHECKLIST.md)：同签名覆盖和真机回归步骤。
- [docs/releases/](releases/)：各公开版本发布说明。
- [docs/research/2026-12-25-iauth-and-reims-go.md](research/2026-12-25-iauth-and-reims-go.md)：iauth 与 Reims-Go 调研。
- [docs/research/2026-12-26-account-store-gaps.md](research/2026-12-26-account-store-gaps.md)：Orbit-1.46 账户与商店兼容缺口分析。
- [docs/UPSTREAM-TRADEMARKS.md](UPSTREAM-TRADEMARKS.md)：上游商标说明。
