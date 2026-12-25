# TASK-001 上游 beta 基线升级攻坚（GPT 6.3 Astra）

派发：大总管（Bai）→ 攻坚工程师 ChatGPT 6.3 Astra（Codex 桌面端，极高模式 / 界面显示 `6.3 Astra Ultra`）

派发时间：2026-12-25 22:48 +08:00

## 范围更正（2026-12-25 22:54，优先于下文）

用户明确「键盘按键不需要修复了」，并让大总管回读了此前 GPT 对话（18:54 已说「键盘问题不需要处理了」；
19:43 撤销双指滚动、暂停文件传输）。大总管已通过 Codex 排队并「引导」把以下更正送入 GPT 当前回合：

1. `MainActivity.java` 3 处失败锚点：**不移植、不重写、不新增**任何键盘/按键释放、`cancelTouches`、
   `updateHardwareKeyboard` 等输入补丁；升级分支直接放弃这 3 条旧补丁，沿用上游 beta 原生输入行为。
   其余补丁与既有功能保持，报告说明移除了哪些键盘相关补丁。
2. 不修/不排期：键盘与功能键接管、双指滚动（已撤销）、文件传输（暂停）、App Store/Apple ID 登录
   （另一位 AI）、ChatGPT 登录验证与代理转接（用户自行登录、保持直连）。
3. 高级参谋职责保留：完成后给出按优先级排序的改进方案，指出路线图遗漏/次序/判断问题，并避免把
   已取消事项排回计划。

下文中的「保留仍必要且不重复的改动」「不删 SlatePort 功能」等要求，凡涉及上述键盘补丁与取消事项的，
以本节为准。其余工作树、输入、签名、提交、测试与验收要求不变。

## 背景

- 稳定主线：`E:\ai\21\SlatePort`，分支 `main`，基线提交 `9676464`。**不要修改这个工作树。**
- 你的独立工作树：`E:\ai\21\SlatePort-upgrade`，分支 `upgrade/upstream-beta`（已从 `main` 建好，`.cache/` 已复制，可直接跑构建）。
- 当前 `tools/build.py` 固定 iDroid v0.12.0（源码 zip + 官方 APK 双哈希）；18 条 `sub()` 锚点在 v0.12.0 全部匹配，但在上游快照 `efeddd5` 与新检出 `a576161` 上仅 15/18，失败 3 处都在 `MainActivity.java` 的输入设备监听区域（`if (!watch && !mac)` 两处、`onInputDeviceRemoved` 一处）。上游新版已原生调用 `macControls.inputDeviceRemoved(id)`、统一 `if (!watch)` 注册，并在 `inputDevicesChanged()` 对 `mac` 提前返回。
- 上游 beta 参考：`E:\ai\21\research\beta-source.zip`（源码，根目录 `iDroid-efeddd5941aee0328b7cb70bcfdb78303b33244f/`，SHA-256 `40617c93bcca2bcb521b8c02d6f5db4406f7dcfef792ae967e2bcd577092b9fe`）；`E:\ai\21\research\beta.apk`（官方 iDroid beta，包名 `dev.idroid.panel`，versionName `0.12.0-281-gefeddd59`，SHA-256 `02ec2c3ac54be34481f12a042715a4fa48d2558d1c23ae00a2b1948d774195bb`）。两者只作构建输入，**不得复制进仓库或提交**。
- 上游参考树：`E:\ai\21\upstream-idroid`（浅克隆 `a576161`）；`E:\ai\21\research\iDroid-efeddd5941aee0328b7cb70bcfdb78303b33244f`（解包快照）。
- 完整现状与约束见 `E:\ai\21\SlatePort\AGENTS.md`、`docs/HANDOVER.md`。

## 目标

在 `upgrade/upstream-beta` 分支上完成一个**可构建、可测试、可回滚**的上游 beta 升级尖刺，作为大总管验收与后续合并的候选：

1. 让 `tools/build.py` 能以 `efeddd5` 源码 + 配套 beta APK 为输入构建 SlatePort（`io.github.jbp201.slateport`）。
2. 逐条重审并移植 overlay 补丁，尤其是 `MainActivity.java` 的 3 处失败锚点：先判断上游新版原生行为是否已覆盖 SlatePort 的「设备移除时释放全部按键 / cancelTouches / updateHardwareKeyboard」，只保留仍必要且不重复的改动；其余锚点与 branding 替换如有漂移一并修正。
3. 处理由于上游 API/资源变化导致的 SlatePort 自有代码（`app/*.java`）或生成的 JNI 桥编译/运行不兼容；不得通过删除 SlatePort 已有功能来「让它编译过」，如确需行为调整必须说明证据。
4. 构建成功后跑 `python tools/test.py`（可带 `E:\ai\21\research\catalog.xml`），并验证连续两次构建 SHA-256 一致（确定性沿用现有实现）；更新必要的测试以覆盖新版本的兼容性。
5. 交付一份简短报告：修改摘要、上游行为判断依据、构建/测试命令与真实输出、未能解决的问题与风险、beta 输入的来源/固定方式建议。

## 输入固定与构建参数

- 优先让 beta 输入可被 `tools/build.py` 以明确常量/哈希固定；如果 `beta.apk`/`beta-source.zip` 的公开来源 URL 无法确认（可查项目历史对话或上游 release/CI 记录），可先支持本地路径/环境变量覆盖，但必须保留现有 v0.12.0 默认行为与哈希校验，不得降低校验强度，不得把二进制写入 git。
- 签名继续用工作树 `.cache/local.p12`（与大总管主线同一测试证书）；不要生成新密钥，不要动 `E:\ai\21\SlatePort\.cache`。
- `versionName`/`versionCode` 可保持 `0.2.0`/200 仅用于尖刺（不要发布）；如需区分可加注释或预发布后缀，并在报告中说明。

## 约束与边界

- 只在 `E:\ai\21\SlatePort-upgrade` 写入；不要改 `E:\ai\21\SlatePort`、`research/`、`upstream-idroid/`。
- 不 push、不建 tag、不建/改 GitHub Release，不调用外网发布接口；只在本地分支提交。
- 保留 GPL-3.0-or-later 头、`NOTICE.md`、APK 内许可证与上游商标约束；不提交 Apple 固件、提取物、密钥、token、Cookie、设备日志。
- 每次 `sub()` 仍需精确匹配；禁止用模糊替换掩盖漂移。不得关闭/绕过现有测试断言；若断言本身需适配新上游，请说明原因并保留同等强度的检查。
- 不修改 `tools/build.py` 的确定性 ZIP 时间戳逻辑与 `tools/test.py` 从 `build.py` 读取版本的做法。
- 若被自身安全审查拦住某一步，停止该步并在报告中写明，由大总管接手。

## 验收标准（大总管执行）

1. `git -C E:\ai\21\SlatePort-upgrade log --oneline main..HEAD` 有清晰提交，工作树干净（未跟踪的构建产物留在被忽略目录）。
2. `python tools/build.py` 在该工作树成功，产物 APK 包名 `io.github.jbp201.slateport`、包含 `SlatePort-NOTICE.md` 与 SlatePort 入口类；原生库来自 beta 引擎 APK 且逐字节一致。
3. `python tools/test.py E:\ai\21\research\catalog.xml` 通过；连续两次构建哈希一致。
4. 审查 diff：v0.12.0 默认路径未回归（可用主工作树/临时副本复核），SlatePort 功能未被删减，补丁必要性有说明。
5. 大总管决定是否合并、是否再上 AVD/实机验证；未经大总管合并前 `main` 保持稳定。

## 回报格式

在完成时给出：分支与提交哈希；修改文件清单；构建/测试输出摘要（含两次构建 SHA-256）；上游 beta 与原 v0.12.0 的行为差异判断；未解决风险；任何未执行事项及原因。

## 收尾记录（2026-12-25 23:35，大总管接管）

- 用户 23:29 指示效率分工：GPT 只做复杂攻坚/答疑，简单实现与收尾由大总管直接完成；要求 GPT 不过度防御性编程、只做必要测试。大总管随后停止 GPT 的本轮收尾。
- GPT 已留下 `tools/build.py` 的 beta 输入固定、notice/品牌替换、输入补丁分支处理，并发现 beta `MacDesktop.resolveLocalGeometry` 改为五参 `portrait` 重载。大总管将其工作三方合并到 v0.3.0，并补齐五参方法体适配、`tools/test.py` 的 beta 引擎检查与 `tools/overlay_audit.py --variant`。
- 结论：TASK-001 目标达成并**合并进主线**（整合提交 `a94f7a7`，opt-in 本地实验基线，默认 v0.12.0 构建不变、不发布 beta APK）。默认构建哈希与 v0.3.0 发布一致；beta 构建两次均为 `52eab3bd…0e32`；68 项 JVM 测试通过；稳定 21/21、beta 17/17 锚点通过；beta APK 结构/原生库/notice/revision/签名检查通过。
- 未完成/风险：GPT 的最终路线图建议未等其输出（效率原因，后续只把真正复杂问题交它）；beta 引擎未在 Y900 实机运行；beta 输入依赖工作区本地文件，未公开分发；`DisplayLink.setSurface(...boolean companion)` 仅静态/编译核对。
