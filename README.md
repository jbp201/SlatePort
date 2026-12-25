# SlatePort

面向联想拯救者 Y900 13 的 Android 本地 macOS 实验环境。基于 [iDroid v0.12.0](https://github.com/tiann/iDroid/tree/v0.12.0) 独立开发，使用不同的包名、界面、启动图和签名，可与上游版本共存。

**当前适配 macOS 27.2.1（26B131）**。应用在 Android 沙盒内运行 macOS 用户空间，由上游兼容层提供所需的内核接口。无需刷机、Root、解锁 Bootloader 或修改分区。它不提供完整虚拟机的安全隔离。

**实机记录**　Y900 13（TB522FU，Android 17）已完成下载安装和本地登录，打开了 Finder、终端、计算器和 Safari。SlatePort 0.2.0 下的 ChatGPT Mac 版 26.1218.51550（ARM64）两次启动均显示登录页。登录和对话功能仍待验证。详见[实机记录](docs/NOTES.md#y900-13-实机记录)和 [ChatGPT 安装说明](docs/NOTES.md#chatgpt-mac-版)。

![SlatePort 在 Android 测试模拟器中的横屏界面，展示空间不足时的提示](docs/tablet.png)

## 开始使用

1. 在 ARM64 Android 设备上安装 [0.2.0 测试 APK](https://github.com/jbp201/SlatePort/releases/tag/v0.2.0) 或按下方说明本地构建。打开应用，拖动空间预算滑块，默认 96 GiB。建议留出至少 70 GiB 的实际可用空间。升级前保存文档，使用相同签名直接覆盖安装，请勿卸载原版本。
2. 选择「检查设备并安装」。确认有使用相关软件的权利后，按照向导核对 CPU、GPU、空间和子进程限制。应用不会自动更改开发者设置。
3. 如勾选自动下载，向导通过后会在非计费网络上从 Apple 请求约 13.7 GB 的适配组件。安装阶段按上游估算需约 65 GB 可用空间，另留 8 GiB 给 Android。保持供电并留在前台。网络切换可能产生流量费用。若已经安装好，直接点「启动 macOS」。
4. 首次进入登录窗口使用本地账户 `darwin`，初始密码同名。请立即修改，不要在此实验环境输入 Apple 账户或其他重要凭据。应用数据、下载和本地文件都会随应用卸载而删除，另存的公共文件除外。
5. 在 macOS 桌面上点按可操作指针。顶部中央的短条可打开触控板选项，点右下角键盘可输入文字。从 Android 切回时，若先看到 SlatePort，点击「启动 macOS」回到会话。

## 平板上的改动

| 功能 | 实现及边界 |
| --- | --- |
| 空间预算 | 64–384 GiB，按 8 GiB 调整。比较应用数据、剩余下载量和安卓余量，检查安装与 DMG 导入。按需占用，系统内写入可超过预算。 |
| 自适应显示 | 冷启动前读取温度状态、省电模式和电池状态，选择 1280、1600 或 1920 px 宽度上限，支持手动选择。向导和设置跟随平板方向。 |
| 官方版本目录 | 读取 [Apple 恢复镜像目录](https://mesu.apple.com/assets/macos/com_apple_macOSIPSW/com_apple_macOSIPSW.xml) 中 MacBookAir10,1 的正式构建。Android 10 及以上可通过下载管理器单独保存官方 IPSW。只有引擎明确适配的构建能安装，新版下载不会更新当前系统。 |
| 应用和文件 | 环境准备完成后可打开 Mac 下载目录或导入 DMG。优先测试可信来源的 ARM64 软件。部分系统服务和第三方应用无法工作。 |
| 简体中文 | 0.2.0 在首次准备环境时为新用户设定简体中文，保留已有偏好。升级时可在 macOS 的「系统设置 → 通用 → 语言与地区」中将简体中文置顶，重新登录。 |
| 键盘、触控板与笔 | 「输入设备」实时显示安卓识别到的键盘、触控板和鼠标。内屏手指可单独选择触屏、相对触控板或绝对鼠标。手写笔指针模式还需实物验证。 |
| 网络诊断 | 在启动页选择「网络诊断」刷新主机网络信息并检查三个公开站点的 DNS 和 HTTPS。该结果只反映安卓侧连接。 |
| 账户 | 仅支持本地登录。使用说明可在系统浏览器中打开 iCloud 网页。系统级 Apple 账户、App Store 与依赖设备认证的服务不受支持，参见 [上游答复](https://github.com/tiann/iDroid/issues/3865)。 |

## 从源码构建

使用 Python 3.10+、JDK 17、Android SDK Platform 37.0 和 Build Tools 36.1.0。设置 `ANDROID_HOME`，将 `java`、`javac`、`jar` 和 `keytool` 加入 PATH。在仓库根目录运行以下命令。

```sh
python tools/build.py
python tools/test.py
```

构建器下载固定的上游源码及配套 APK，校验 SHA-256，在 `build/` 重新生成 Java 源码和资源，编译新的应用层，复用原版未改动的 ARM64 运行库和支持文件。不会运行下载的 APK。应用本体不包含 macOS。产物位于 `dist/SlatePort-v0.2.0.apk`。本机测试密钥在 `.cache/local.p12`，请勿分享，跨签名不能直接覆盖安装。

详见[架构、验证与限制](docs/NOTES.md)、[来源和许可](NOTICE.md)及 [GPL 许可](LICENSE)。这是独立项目，与 Apple、联想、Google 和 iDroid 团队没有隶属关系。macOS 受 [Apple 软件许可](https://www.apple.com/legal/sla/) 约束，通常仅授权在 Apple 品牌硬件上运行。能访问下载地址不等于取得许可。

维护者与协作代理请先读 [AGENTS.md](AGENTS.md) 和[接管手册](docs/HANDOVER.md)。
