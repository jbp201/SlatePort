# 外部项目调研：tiann/iauth 与 Nwflower/Reims-Go

日期：2026-12-25。范围：只做源码/文档核查，未执行刷机、未改动系统分区、未登录任何 Apple 账户。

## 1. tiann/iauth（Apple Account / iCloud / App Store）

- 仓库：<https://github.com/tiann/iauth>（GPL-3.0，已克隆到 `research\iauth`，HEAD `88c16e9`，2026-12-25）。
  文档明确说明它是 **iDroid iOS 27.2.1（`24B156`, `iPhone14,7`）来宾内的 rootless Sileo `.deb` 插件**
  `dev.idroid.ext.appleauth`，不是 macOS 组件。
- 组成（`docs/architecture.md`）：
  - `idroid-anisetted`（`arm64e`，iOS SDK）：本地 HTTP `127.0.0.1:6969`，提供 GSA ADI Anisette、Store AMD/DSID MD、KBSYNC、SAP-200 签名；依赖 `apple-auth v0.1.3` + MbedTLS 3.6.2。
  - `idroid-nacd`（`arm64` 非 PAC，iOS SDK）：`127.0.0.1:19836`，Unicorn ARM64 执行 iOSStore NAC/AppleAccount 26A434，
    处理 `setup.icloud.com/setup/qualify/{cert,session}` 的 `X-MMe-Nas-Qualify` 头。
  - `TweakInject.dylib` + `AuthCompat.dylib`（`arm64e`，iOS SDK）：通过 `/var/jb`、`DYLD_INTERPOSE`、ObjC runtime hooks 注入
    `akd`、`accountsd`、`appleaccountd`、`cdpd`、`mobileactivationd`、`AppStore`、`appstored`、`amsaccountsd`、
    `itunesstored`、`storekitd` 等 iOS 进程；`AuthCompat.plist` 用进程 allowlist 控制加载。
  - 构建（`build.sh`）要求 macOS + Xcode iOS SDK（`xcrun -sdk iphoneos`，arm64e），并需要 `cmake`、`adb` 等；
    当前 SlatePort 开发环境是 Windows，无 Xcode/iOS SDK，不能直接编译该 `.deb`。
- **macOS 适用性**：`README.md`、`docs/compatibility.md` 的验证矩阵全部是 iOS/iDroid 来宾，没有 macOS 系统级 Apple 账户
  或 macOS App Store 的成功记录。仓库中唯一的 macOS 文件 `tools/macos_nac_relay.m` 只是可选的宿主机 loopback NAC 调试中继
  （依赖 macOS 原生 `AppleAccount.framework` 的 `AAAbsintheSigner`），并不注入 macOS 的 AuthKit/Store 进程，也不是完整方案。
  macOS 来宾已有自己的系统框架/守护进程/沙盒与 `DYLD_INSERT_LIBRARIES` 限制，不能把 iOS `.deb` 直接塞进 macOS 使用。
- 公开文档同时明确不包含 FairPlay DRM 解密/绕过（`cryptid=1` 的 App Store 加密 App 仍无法在 iDroid 启动）；这是独立于登录适配的
  另一项限制。
- **结论**：iauth 是 iOS 来宾路的成熟方案，对 macOS 只能借鉴其「本地签名/资格服务 + 进程兼容层」的架构思路，不能直接复用产物。
  真正落地 macOS Apple ID/iCloud/App Store 需要单独的 macOS 原生移植（macOS SDK 编译、针对 macOS AuthKit/AppleAccount/AMS/Store
  的 hook、macOS 侧签名/注入机制、双因素与账户验证）；当前环境缺少 macOS 工具链，需作为下一阶段攻坚项单独立项和验证。
  本次未完成该 macOS 移植，也未声称已能登录 Apple ID/App Store。

## 2. Nwflower/Reims-Go（性能与 GPU 路线）

- 仓库：<https://github.com/Nwflower/Reims-Go>（Apache-2.0，GitHub 元数据 2026-12-25：Go、5515 stars，默认分支 `main`）。
  README 自述为 **Windows x86 平台的 macOS 虚拟机启动器**（QEMU/Wails，Vulkan 独立 GPU；Apple Silicon 侧另需实验性 Nvibold runner，
  且该预览不支持快照/挂起/共享文件夹/Reims vGPU）。
- GPU 管线：macOS Metal → 来宾驱动 → `reims-vgpu` → `metal2vulkan` → 宿主 Vulkan。它强调的是 Windows 虚拟化环境里的
  GPU 加速与 VM 管理/兼容层，不是 Android 应用沙盒里的内核替身。
- 与 SlatePort/iDroid 比较：
  - Y900 13 是 **ARM64 Android**，macOS 27.2.1 也是 ARM64 用户空间。iDroid 的 `ikernel` 通过 seccomp 截获
    guest `svc #0x80` 并在同 ISA 的 Android 内核上原生执行，**不需要 CPU 指令翻译/二进制翻译**；这比在 x86 Windows 上跑
    虚拟机（需要虚拟化/可能跨架构翻译）更直接，也是 SlatePort 现有架构。
  - GPU 方面 SlatePort 已复用 iDroid 的硬件渲染路线（`reims-vgpu` + `metal2vulkan` → Android Vulkan），上游引擎内已带
    Turnip/PanVK 等驱动回退；`Gpu.DriverMode` 可选 AUTO/TURNIP/PANVK/SYSTEM，AUTO 默认优先可用硬件驱动。
    Reims-Go 的 GPU 管线与当前方向一致，没有证据表明换成 Windows VM/QEMU 栈能在 Y900 上更快；反而会丢失原生 ARM64 直跑优势。
  - 可借鉴的更多是产品层面的 VM 管理/运维思路（图形化控制台、驱动/分辨率预设、诊断、自动更新、资源面板），不是替换现有
    `ikernel`/Vulkan 引擎。所谓「吃满 CPU/GPU/内存」应通过暴露并默认使用最高刷新率/硬件驱动、合理的 `--p-cores`/`--home-cores`
    调度实验开关、动态共享内存说明与监控实现，而不是引入跨架构翻译层。
- **结论**：继续走 iDroid 原生 ARM64 用户空间 + 硬件 Vulkan 渲染路线；不引入二进制翻译。v0.4.0 已在控制台暴露刷新率、GPU 驱动、
  性能浮层、CPU 调度 flags 与内存动态共享信息，便于实测比较。
