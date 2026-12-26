# SlatePort 工程说明

## 项目概览

SlatePort 是面向联想拯救者 Y900 13 的 Android 本地 macOS 环境，基于
[tiann/iDroid v0.12.0](https://github.com/tiann/iDroid/tree/v0.12.0)（GPL-3.0-or-later）独立构建。

- Android 包名：`io.github.jbp201.slateport`；启动页：`SlateActivity`；macOS 会话入口为上游 `MainActivity`。
- 目标环境：默认 macOS 27.2.1（26B131，已验证且保留原系统），另提供可选 macOS 27.3.1（26C91）独立准备路径
  （当前状态见 `docs/NOTES.md`）；MacBookAir10,1；ARM64 Android 上由 `ikernel` 替代 XNU 运行 macOS 用户空间。
- 当前源码版本为 `0.11.0`（versionCode `1100`），单一应用内保留 27.2.1 与 27.3.1 的独立数据目录。
  `0.8.0` 至 `0.11.0` 均未在 Y900 安装，最近一次已验证安装和登录仍为 `0.6.0/600`；新候选尚无公开 Release，正按版本顺序串行安排实机验证；最新公开预发布仍为 `0.5.1`，最新正式 Release 为 `0.4.0`。
- 稳定版从官方 iDroid v0.12.0 复用大部分运行库与资源。自 0.6.0 起，`libikernel.so`、`libfwprep.so`
  不再复用预构建快照，而是由 `tools/native_runtime.py` 从固定提交 `ef1b39e5a4d042cd524f1823180c2587aef50417`
  的 `enoootina/iDroid` Orbit-1.46 源码（SHA-256 校验，GPL-3.0-or-later）加三份补丁在本机编译：
  `tools/patches/mac-apfs.patch`（参考 tiann/iDroid PR #4385 的 APFS 拓扑修复）、
  `tools/patches/mac-version.patch`（版本/构建号识别与首次登录偏好）和
  `tools/patches/mac-26C91-install.patch`（fwprep 的 26C91 独立暂存安装选择，默认固件与设备身份不变）。
  0.4.1 至 0.5.2 历史版本使用预构建库；这两个库提供 macOS 软件钥匙串、按需 Apple 账户/商店服务、
  iCloud Drive 代理等兼容能力，其余运行库与支持资源仍来自官方 v0.12.0。

## 构建与测试

稳定版构建需要 Python 3.10+、JDK 17、Android SDK Platform 37.0、Build Tools 36.1.0、Android NDK
29.0.14206865（或通过 `ANDROID_NDK` 指向该版本）、Go 1.26.x（`tools/fwprep/go.mod` 要求 1.26.0）、
CMake 3.22+ 与 Ninja；设置 `ANDROID_HOME`（或 `ANDROID_SDK_ROOT`）供 `tools/native_runtime.py` 定位 SDK/NDK，
并将 `java`、`javac`、`jar`、`keytool` 加入 PATH。

```powershell
Set-Location E:\ai\21\SlatePort
python tools/build.py
python tools/test.py
```

- 构建器下载经 SHA-256 校验的 v0.12.0 源码/官方 APK；稳定版另从固定 Orbit-1.46 源码（SHA-256 校验）
  加三份补丁编译 `libikernel.so`、`libfwprep.so`，再在 `build/` 下生成源码、资源和应用层，使用 `aapt2`、
  `javac`、D8、`zipalign`、`apksigner` 生成 `dist/SlatePort-v<版本>.apk`。
- `tools/build.py` 通过 `tools/macos_target.py` 把 `tools/profiles/26C91.json` 的归档信息绑定到
  `Device`、`FirmwareDownload`、`DownloadService`、`FirmwareInstall` 与 `IosFiles`；`app/MacTarget.java`
  管理同一应用内双系统目录（26C91 为 `files/mac-26C91`）、显式选择与切换限制。稳定版产物为单一 APK，
  同时包含默认 26B131 与可选 26C91，不生成另包。
- 源码变换集中在 `tools/build.py` 的 `sub()` 精确锚点替换；上游文件变化导致锚点不唯一时应修正补丁，不做模糊匹配。
- `tools/test.py` 运行 profile/recovery 合成用例和纯 JVM 策略用例，并在 `dist/SlatePort-v<版本>.apk` 存在时检查 APK 结构、内嵌许可证、JNI 桥、
  原生库来源与 26C91 标记；可在命令后附加本地 Apple 公开目录 XML 路径（如 `python tools/test.py catalog.xml`）
  额外解析并打印目录版本。
- 可选本地 beta 基线由环境变量 `SLATEPORT_BETA_DIR` 指定，输入与校验常量在 `tools/build.py`；
  默认稳定构建不启用；beta 路径不提供 26C91 独立系统入口，且未在 Y900 实机验证。
- 当前开发机为 Windows；稳定版现在通过 `tools/native_runtime.py` 在本地编译 `libikernel.so`、`libfwprep.so`；
  上游 `ios` 构建部件仍需 macOS/Xcode，未重新编译。

## 代码地图

- `app/Plan.java`：空间预算、分辨率、版本比较等纯策略；`tests/PlanTest.java` 覆盖这些逻辑。
- `app/SlateActivity.java`：启动页、系统版本入口与独立系统提示、桌面分辨率选项、HiDPI 提示、使用说明、空间预算交互。
- `app/MacTarget.java`：管理 26B131/26C91 档案、同一应用内的独立目录与显式选择/切换限制，不停止正在运行的 macOS。
- `app/MacFirmwareRecovery.java`：仅为显式继续中的 26C91 组件核对尺寸/CRC，定向移除已确认损坏的普通文件，保留其它组件和原下载断点。
- `app/SlateConsole.java`：会话内控制台与「性能与资源」面板。
- `app/SlateUpdater.java`：GitHub Releases 检查、更新弹窗、下载/重试/续传、SHA-256 校验与系统安装器调用。
- `app/CoastView.java`、`BootAnimation.java`、`SlateFlow.java`、`SpaceGuard.java`、`SlatePort` 其他 `app/*.java`：
  启动图、安装流程、存储约束、输入辅助等；其余 Java 来自上游并经 `tools/build.py` 改名/适配。
- `tools/overlay_audit.py`：只读检查上游锚点和 JNI 桥兼容性。
- `tools/native_runtime.py`：下载并校验固定 Orbit-1.46 源码，应用 `tools/patches/` 补丁并编译
  `libikernel.so`、`libfwprep.so`；当前三份补丁为 `tools/patches/mac-apfs.patch`（参考 tiann/iDroid PR #4385）、
  `tools/patches/mac-version.patch` 与 `tools/patches/mac-26C91-install.patch`。
- `tools/macos_target.py`、`tools/profiles/26C91.json`、`tools/macos_profile.py`：绑定并只读核对 26C91 归档、
  成员、尺寸与版本信息。

## 技术约束

- `.cache/local.p12` 是本地测试签名密钥，不提交、不外传、不删除；所有公开版本使用同一签名，升级不得卸载应用。
- 仓库为 GPL-3.0-or-later；保留 `LICENSE`、`NOTICE.md`、上游商标声明及 APK 内嵌 `assets/NOTICES.txt`。
- 不提交 Apple 固件、恢复镜像、解密产物、账户数据、设备完整日志或密钥；`research/` 为工作区资料，不纳入仓库。
- `tools/build.py` 的精确锚点与哈希校验不得降低；发布件不静默替换，修订需新版本号和新的验证记录。
- 未在真机验证的能力只记录为待验证，不将兼容入口可用等同于真实账户或支付/下载全流程可用。

## 版本与发布事实

- 最新预发布：`v0.5.1`（versionCode 501），tag 指向提交 `617a36a`；包含深色更新弹窗、按钮大字体自适应、
  下载重试/续传、旧任务清理、旧安装包清理、Apple 账户实验指引、4K HiDPI 引导。
- 最新正式 Release：`v0.4.0`。
- 当前源码版本为 `0.11.0`（versionCode 1100），尚未发布公开 Release，正按版本顺序串行安排实机验证。
- `v0.4.7` 因更新弹窗按钮高度缺陷已撤回，未保留 Release/tag；`v0.4.8`、`v0.5.0` 是内部真机验证版本，未公开。
- Y900 13 已通过 ADB 同签名保留数据覆盖安装到 `v0.6.0/600`，原有 macOS 27.2.1（26B131）4K 桌面完成登录验证
  且原系统保留；此前已验证覆盖到 `v0.5.2/502`，最近一次自动更新全流程验证为 v0.5.0 → v0.5.1。
- macOS 内 App Store 可加载首页推荐；Apple 账户可进入密码输入步骤。真实 Apple ID 登录完成、重启后会话保持、
  iCloud 同步、购买及下载安装尚未验证。当前环境没有 Secure Enclave 等价硬件隔离。
- 系统版本入口与切换限制：启动页「系统版本」的「检查目录」只查询 Apple 目录；稳定版显示
  「macOS 27.3.1 · 暂不可启动」或「返回原系统 · macOS 27.2.1」，打开「选择 macOS 系统」。
  「查看原版 IPSW」/整包下载只保存完整恢复镜像，不触发安装、升级或切换系统。两系统各有目录
  （26C91 为 `files/mac-26C91`）并共用应用空间预算；切换不覆盖原系统、不开始下载。运行 macOS 时须先保存工作
  并从控制台关闭 macOS；有下载、安装或应用解包任务时须先暂停或等待完成。
- 26C91 可在同一应用内显式选择并单独准备：四组件约 13.72 GB 已在 Y900 下载、校验并解包，安装停在共享缓存
  匹配、尚未登录或进入桌面；当前候选对无已核对专用配置的版本明确拒绝并保留已有下载与暂存，切回 27.2.1
  已重新登录验证且空间预算恢复 96 GiB。默认目标仍为已验证的 macOS 27.2.1（26B131）。
  详见 `docs/NOTES.md` 和 `docs/research/2026-12-26-macos-26C91.md`。

## 上游与参考资料

- `research\iDroid-0.12.0`：官方 v0.12.0 解包源码。
- `upstream-idroid`：上游 main 浅克隆，最近核对 HEAD `a576161`（2026-12-25）。
- `research\orbit-146-source`：下游 Orbit-1.46 完整源码（`ef1b39e5`），用于核对两个覆盖库的行为与诊断脚本。
- tiann/iDroid PR #4385：APFS 修复参考，SlatePort 对应补丁为 `tools/patches/mac-apfs.patch`。
- [docs/research/2026-12-26-macos-26C91.md](docs/research/2026-12-26-macos-26C91.md)：26C91 归档、共享缓存匹配边界与待验证项。
- [docs/NOTES.md](docs/NOTES.md)：各版本技术变更、构建哈希与真机验证记录。
- [docs/HANDOVER.md](docs/HANDOVER.md)：当前项目状态、已知问题与后续技术验证点。
- [docs/Y900-CHECKLIST.md](docs/Y900-CHECKLIST.md)：Y900 同签名覆盖、会话、界面和性能回归步骤。
