# SlatePort 工程说明

## 项目概览

SlatePort 是面向联想拯救者 Y900 13 的 Android 本地 macOS 环境，基于
[tiann/iDroid v0.12.0](https://github.com/tiann/iDroid/tree/v0.12.0)（GPL-3.0-or-later）独立构建。

- Android 包名：`io.github.jbp201.slateport`；启动页：`SlateActivity`；macOS 会话入口为上游 `MainActivity`。
- 目标环境：macOS 27.2.1（26B131），MacBookAir10,1；ARM64 Android 上由 `ikernel` 替代 XNU 运行 macOS 用户空间。
- 当前源码版本为 `0.5.2`（versionCode `502`）。已公开的预发布版本为 `0.5.1`（versionCode `501`）。
- 稳定版从官方 iDroid v0.12.0 复用大部分运行库与资源；`libikernel.so`、`libfwprep.so` 来自下游
  `enoootina/iDroid` 的 Orbit-1.46（提交 `ef1b39e5a4d042cd524f1823180c2587aef50417`，GPL-3.0-or-later）。
  这两个库提供 macOS 软件钥匙串、按需 Apple 账户/商店服务、iCloud Drive 代理等兼容能力，其余运行库仍来自官方 v0.12.0。

## 构建与测试

需要 Python 3.10+、JDK 17、Android SDK Platform 37.0、Build Tools 36.1.0；设置 `ANDROID_HOME`。

```powershell
Set-Location E:\ai\21\SlatePort
python tools/build.py
python tools/test.py E:\ai\21\research\catalog.xml
```

- 构建器下载经 SHA-256 校验的 v0.12.0 源码/官方 APK 及账户兼容引擎快照，在 `build/` 下生成源码、资源和应用层，
  使用 `aapt2`、`javac`、D8、`zipalign`、`apksigner` 生成 `dist/SlatePort-v<版本>.apk`。
- 源码变换集中在 `tools/build.py` 的 `sub()` 精确锚点替换；上游文件变化导致锚点不唯一时应修正补丁，不做模糊匹配。
- `tools/test.py` 运行 73 项纯 JVM 用例，并检查 APK 结构、内嵌许可证、JNI 桥与原生库来源。
- 可选本地 beta 基线由环境变量 `SLATEPORT_BETA_DIR` 指定，输入与校验常量在 `tools/build.py`；
  默认稳定构建不启用，beta 路径未在 Y900 实机验证。
- 当前开发机为 Windows；上游 `ios` 构建部件需要 macOS/Xcode，本地未重新编译原生库。

## 代码地图

- `app/Plan.java`：空间预算、分辨率、版本比较等纯策略；`tests/PlanTest.java` 覆盖这些逻辑。
- `app/SlateActivity.java`：启动页、桌面分辨率选项、HiDPI 提示、使用说明、空间预算交互。
- `app/SlateConsole.java`：会话内控制台与「性能与资源」面板。
- `app/SlateUpdater.java`：GitHub Releases 检查、更新弹窗、下载/重试/续传、SHA-256 校验与系统安装器调用。
- `app/CoastView.java`、`BootAnimation.java`、`SlateFlow.java`、`SpaceGuard.java`、`SlatePort` 其他 `app/*.java`：
  启动图、安装流程、存储约束、输入辅助等；其余 Java 来自上游并经 `tools/build.py` 改名/适配。
- `tools/overlay_audit.py`：只读检查上游锚点和 JNI 桥兼容性。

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
- `v0.4.7` 因更新弹窗按钮高度缺陷已撤回，未保留 Release/tag；`v0.4.8`、`v0.5.0` 是内部真机验证版本，未公开。
- Y900 13 已通过 ADB 同签名覆盖安装到 `v0.5.2/502`。最近一次自动更新全流程验证为 v0.5.0 → v0.5.1。
- macOS 内 App Store 可加载首页推荐；Apple 账户可进入密码输入步骤。真实 Apple ID 登录完成、重启后会话保持、
  iCloud 同步、购买及下载安装尚未验证。当前环境没有 Secure Enclave 等价硬件隔离。

## 上游与参考资料

- `research\iDroid-0.12.0`：官方 v0.12.0 解包源码。
- `upstream-idroid`：上游 main 浅克隆，最近核对 HEAD `a576161`（2026-12-25）。
- `research\orbit-146-source`：下游 Orbit-1.46 完整源码（`ef1b39e5`），用于核对两个覆盖库的行为与诊断脚本。
- [docs/NOTES.md](docs/NOTES.md)：各版本技术变更、构建哈希与真机验证记录。
- [docs/HANDOVER.md](docs/HANDOVER.md)：当前项目状态、已知问题与后续技术验证点。
- [docs/Y900-CHECKLIST.md](docs/Y900-CHECKLIST.md)：Y900 同签名覆盖、会话、界面和性能回归步骤。
