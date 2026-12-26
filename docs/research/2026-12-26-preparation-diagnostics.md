# 离线来宾准备诊断

`python -B tools/macos_profile.py diagnose <root-or-root.new> --build <26B131|26C91>` 只读汇总三类相互独立的证据：SystemVersion.plist 中的产品版本/构建号、`System/Library/Caches/idroid/identity` 中供应用来宾使用的机型/版本/构建号，以及共享缓存头标识与 `sbin/launchd` 是否存在。它在缺少身份或启动入口时仍报告其余证据，便于区分未到 registry 阶段的暂存与已完成准备的根目录。缓存 UUID 仅作为来源标识输出，不能证明相应运行库支持该缓存。

离线目录检查无法观测正在运行来宾的 `kern.osversion`、`kern.osproductversion` 或 `kern.version`，会明确打印 `NOT CHECKED`。不从产品构建号或应用身份推导 Darwin 接口值。成功结果只表示根目录中的元数据和入口文件存在，不代表已验证启动、登录或运行时兼容。该命令不安装、修改或启动系统。

合成目录回归测试由 `python tools/test.py` 一并运行。样本不含 Apple 系统文件，覆盖完整的 26B131 元数据、26C91 在缓存检查后缺身份的暂存、混合构建、损坏缓存头、缺少目录和非法 plist。

## 后续证据路径

1. 继续使用公开 Apple 目录和归档元数据绑定 MacBookAir10,1、构建号和归档成员，保持安装目录隔离。
2. 只接纳有出处、明确对应 J313AP 和精确 macOS 构建号的公开运行库实现。记录该实现的固定提交、源码摘要和适用的 UUID 清单。
3. 在合成 cache-header 与安装目录样本中验证完全匹配、跨构建拒绝、校验前后不改写和旧 26B131 结果稳定。
4. 仅当上述证据形成后，再安排受控真机验证。当前 `b24f50e5a1503af684dfd76c8ae3be44` 没有已验证的 26C91 配置，诊断结果不能改变拒绝条件，也不能作为启动支持声明。

这条路径不要求反汇编来宾、推测私有 ABI、处理签名或完整性机制，也不需要重新下载已保留的恢复组件。
