# R-001：Orbit 1.46 的 macOS Apple 账户与 App Store 下载兼容缺口（只读调研）

来源：GPT 6.3 Astra Ultra 于 2026-12-26 02:45–03:00 对 `enoootina/iDroid` Orbit-1.46（`ef1b39e5`）源码的只读分析。GPT 明确只评估正常服务调用和可观测错误，不提供替代设备认证的实现。以下区分源码事实与需实机日志验证的推断，不把进入密码步骤等同于登录成功。

## 1. 账户服务现状

- 源码事实：`tools/fwprep/launchd.go:930` 的 `accountBootJob()` 保留 `accountsd`、`akd`、`appleaccountd`、`amsaccountsd`、`apsd` 的原有启动条件；`tools/fwprep/macos.go:1319` 的 `pruneMacLaunchd()` 保留相关 MachServices 供按需启动。
- 源码事实：`kernel/aks.h` 有软件 KeyStore 与用户数据保护状态实现，部分依赖真实安全硬件的能力仍返回不支持；`macos.go:661` 说明恢复账户服务 IPC 端点并不提供硬件设备认证。
- 推断：真实密码提交后的失败可能发生在认证、账户状态写入或服务间通信。目前没有真实凭据结果，无法定位到具体 XPC/返回码；涉及替代硬件认证不在本次范围。

## 2. App Store 下载链（业务阶段）

| 阶段 | 相关服务 |
| --- | --- |
| 首页与商品信息 | App Store、`jetpackassetd` |
| 媒体账户状态 | `amsaccountsd`、`commerce` |
| 获取请求 | `appstoreagent`、AMS |
| 下载与安装 | `storedownloadd`、`storeassetd`、`installd` |

- 源码事实：`tools/fwprep/launchd_test.go:4461` 的 `TestMacAccountServicesOnDemand` 已覆盖 `commerce`、`amsengagementd`、`appstoreagent`、`appstored`、`bird`、`cloudd` 等服务的保留。但测试未完整覆盖实际下载阶段，也没有证明所有 XPC 调用都能完成。

## 3. 优先改进建议（普通兼容性，尚未证明与实际故障的因果关系）

| 优先级 | 文件/函数 | 建议及验收 |
| --- | --- | --- |
| P0 | `macos.go / refreshMacLaunchd` | 增加缓存与磁盘服务定义一致性检查，验证升级后注册完整性。 |
| P0 | `macos.go / pruneMacLaunchDir` | 记录因程序缺失、解析失败而丢弃的作业数量，避免静默丢失。 |
| P0 | `macnet.go / syncMacEthernet` | 验证切换网络后的路由与 DNS 一致性，保留用户网络设置。 |
| P1 | `launchd_test.go` | 补充下载服务注册、生命周期和跨版本迁移测试。 |
| P1 | `NetworkLink.java` | 增加网络变化后的可达性诊断，区分 DNS、TLS、连接超时。 |

这些建议来自下游 Orbit 自身的维护脚本与诊断流程，仅作为后续观察方向；SlatePort 当前只复用其两个原生库，不能假设 Orbit 的 Java 侧诊断面板已经存在。

## 4. 已有诊断能力与应观察的指标

- Orbit 内核/准备器使用标记 `/System/Library/xpc/idroid-account-check`、`/System/Library/xpc/idroid-store-check`、`/System/Library/xpc/.launchd.pruned`（当前标记 `mac-store-22`）。Orbit-1.46 的 `scripts/macos-store-*.sh`、`macos-account-ready.sh` 为 macOS 访客内无 sudo 的只读或会话级诊断脚本；它们不是 SlatePort 当前已打包的 UI。
- `OrbitCounts.watch()` 的启动条件限定 iOS；SlatePort 只复用 Orbit 原生库，不能直接假设 macOS 已有该计数面板。
- 用户真实登录/下载失败时重点观察五分钟窗口：`NSURLErrorDomain`、XPC 4097/4099、`AMSErrorDomain` 错误计数，以及账户/商店服务注册域和网络可达性。
- 应用侧日志位置：`files/mac/ikernel.log`、`ikernel.previous.log`、`fwprep-job.log`。只保留脱敏的错误类别、时间与计数，不导出凭据、原始消息或账户标识。

## 5. 验收分段

分别记录：①账户登录完成；②重启后会话保持；③商店显示账户；④免费应用获取请求；⑤下载完成；⑥安装成功；⑦应用启动。特别区分「获取请求未建立」与「已开始传输后失败」，不要用一个“商店能用”概括全部阶段。真实账户凭据只能由用户本人输入，GPT/大总管均不应读取或索取。
