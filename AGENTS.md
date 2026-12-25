# AGENTS.md — SlatePort 维护与协作手册

本文件是接手本仓库的代理与维护者的第一入口。完整现状、验证证据、技术债和路线图见
[docs/HANDOVER.md](docs/HANDOVER.md)。

## 角色与分工

以下分工由项目所有者于 2026-12-25 指定，在后续会话中持续有效。

- **大总管（项目负责人）**：DeepSeek Harness 会话中的 Bai。负责需求拆解、优先级、任务单、
  上下文准备、验收、本地实现与修复、构建发布、文档记录、GitHub 操作和实机验证；对最终交付负责。
  安全审查挡住而 GPT 不做的部分，由大总管直接完成，不反复要求 GPT 越过其自身审查。
- **攻坚工程师**：ChatGPT 6.3 Astra，运行在桌面端 Codex 应用里，推理强度选 **极高**
  （接管实测：该窗口底部模型区显示 `6.3 Astra Ultra`、输入区权限为「完全访问」；
  派活前以界面实际档位为准，若被改动则先确认或切回用户指定的最高档）。
  适合交给它的工作：需要长时间推理或攻坚的架构设计、上游大版本迁移与补丁重写、
  `ikernel`/JNI/GPU/网络等底层根因分析、性能剖析、复杂兼容性问题和难复现缺陷的方案。
  **它同时是高级参谋与方案评审**：GPT 模型能力更强、做事更仔细，但输出 token 慢；
  大总管输出快、负责执行与汇总，必须主动请 GPT 提改进方案并认真听取其建议，把完整事实、
  测试输出、diff 与用户决定同步给它，不能让它只当被动执行的手，也不能因信息不对等
  浪费它的判断力。对 GPT 的建议逐条评估：采纳的落地并回报结果，不采纳的写明技术理由。
  **效率分工（用户 2026-12-25 23:29 明确）**：GPT 输出很慢，只让它做真正复杂/攻坚的问题，
  或回答大总管不懂的问题；简单实现、收尾、测试适配、文档、构建发布由大总管直接完成。
  给 GPT 派活时明确要求：**不要防御性编程，不要堆过量测试，只在必要的地方做必要测试**；
  能由大总管自行构建/测试验证的，不再等 GPT 逐项完成。
  **UI 由 GPT 负责（用户新指示）**：SlatePort 的界面设计、视觉与交互统一交给 GPT 完成，
  大总管不自作主张定 UI 样式；大总管只提供功能规格、现有配色/布局约束、设备截图与验收结果，
  并向 GPT 明确「做好看点、与启动页风格统一」。后续任何新页面或改版先派 GPT。
  **通道**：当前用桌面 Codex GUI 的已有长对话（上下文完整）。已安装的 `subagent_codex` 插件 0.4.0-alpha.1
  可在任务完成后自动通知本会话，但捆绑 CLI 目前 `Not logged in`，实测 initialize 失败；修好前不依赖它。
  通过电脑操作驱动该应用；它在 CUA 应用列表中的 identity 显示为 `OpenAI.Codex_2p2nqsd0c76g0!App`
  （displayName「ChatGPT」）。**优先复用已有项目上下文的对话**：标题以
  「我如果要给联想y900 13寸 16+512g系统刷双系统…」开头的那一条；它知道 0.1.0 → 0.2.0 与
  ChatGPT Mac 验证的前因后果。给 GPT 的任务单要写清：工作目录 `E:\ai\21\SlatePort`、
  目标与验收标准、必须遵守的约束、可参考的上游树、交付形式（补丁/提交/分析报告）。
- **同一时间只允许一个写者**。GPT 在改仓库时，大总管不改同一批文件；GPT 交付后由大总管
  审查 diff、跑构建与测试、在模拟器/实机验证后才接受。委派与验收结论写入
  [docs/HANDOVER.md](docs/HANDOVER.md) 的任务日志。
- **GitHub**：账号登录在 Edge 浏览器中。本机没有 `gh` CLI，也没有 `GH_TOKEN` 环境变量；
  `git push` 若无法非交互认证，就用电脑操作已登录的 Edge 完成推送、Release 或设置修改。
  不读取或导出浏览器 Cookie、密码、令牌。远端为 `https://github.com/jbp201/SlatePort.git`。
- **设备息屏**：所有者已将平板息屏时间设为 10 分钟；息屏后用其在本会话提供的数字解锁码解锁（解锁码只用于当次输入，不写入仓库或日志）。夜间自动操作前若屏幕熄灭，先唤醒再解锁；用户正在操作平板时暂停输入。
- **设备**：2026-12-25 23:32 所有者已接入联想 Y900 13（TB522FU，Android 17，serial `HA2JCVYA`，
  物理屏 2560×3840 / density 400）。连接可能随后断开，操作前先 `adb devices -l` 确认；
  覆盖安装用 `adb install -r`，禁止卸载。实机取证步骤与结果见 [docs/HANDOVER.md](docs/HANDOVER.md)；
  不得在无证据时声称实机通过。

## 项目速览

SlatePort 是面向联想 Y900 13 的 Android 本地 macOS 实验环境，基于 tiann/iDroid v0.12.0
（GPL-3.0-or-later，保留上游商标声明），独立包名 `io.github.jbp201.slateport`、自绘界面、
独立图标/启动图与本地测试签名，可与上游共存。应用不包含任何 Apple 固件。

- 入口：`SlateActivity`；向导：上游 `SetupActivity` 经 `SlateFlow`/`SpaceGuard` 改造；
  启动：上游 `MainActivity`；图形帧回调经生成的 JNI 桥转回新包名下的 `DisplayLink`。
- `tools/build.py`：下载并校验固定 SHA-256 的 v0.12.0 源码与配套 APK，把上游 `app/` 解到
  `build/app`，按精确字符串锚点打补丁、改包名/品牌、生成 JNI 桥，再用 SDK 工具链
  `aapt2`/`javac`/D8/`zipalign`/`apksigner` 打包签名。任一锚点不是恰好出现一次就中止。
- `app/*.java`：SlatePort 自有代码（启动页与资源预算、显示档位、目录查询、平板输入面板、
  网络诊断、默认简体中文种子等），构建时复制进生成的包。
- `tests/PlanTest.java`：纯 JVM 测试（空间/自动下载/分辨率/版本/目录解析/XML 防护/笔键/
  语言种子）；`tools/test.py` 另外检查已构建 APK 的结构、运行时库哈希、许可证与 JNI 桥。
- 版本：`0.5.1`（versionCode 501，更新弹窗大字体可访问性/旧包清理 + 自动更新重试 + UI-003 使用说明 + Orbit-1.46 账户引擎）。APK SHA-256 为
  `b3a72b6ed83e115ee1d01f25c22cdbf736b68fe9ab497bb31edf4969960eb54f`；上一个公开预发布 v0.4.9 为
  `2fdbc111f16f1fd91428d6a3fdcac6b125fc9acb0f74d638a7b954629e54698a`。v0.4.7 因更新弹窗按钮缺陷已撤回；v0.4.8、v0.5.0 为内部真机候选，未公开。
  0.5.1 合并 GPT c162541 的 WRAP_CONTENT 按钮/去占位View/断行策略，更新说明只保留更新内容；新增私有下载目录旧 `SlatePort-*.apk` 清理（v0.5.0 真机已验证删除3个旧包）。真实 Apple ID 登录完成、iCloud 同步与购买/下载安装仍未验证。

## 常用命令

```powershell
Set-Location E:\ai\21\SlatePort
python tools/build.py                       # 约 23 秒；产物 dist\SlatePort-v<版本>.apk
python tools/test.py                        # JVM 测试 + 对现有 dist APK 的结构检查
python tools/test.py E:\ai\21\research\catalog.xml   # 额外用本地 Apple 目录样本验证解析
python tools/overlay_audit.py <iDroid源码zip或根目录>  # 只读审计锚点与 JNI 桥兼容性（不替代构建时强校验）
$env:SLATEPORT_BETA_DIR='E:\ai\21\research'; python tools/build.py   # 可选：本地 iDroid beta(efeddd5) 实验构建，版本号跟随 VERSION
python tools/test.py E:\ai\21\research\catalog.xml                   # 设置了 SLATEPORT_BETA_DIR 时按 beta 引擎/修订校验 APK
python tools/overlay_audit.py --variant beta E:\ai\21\research\beta-source.zip   # beta 变体锚点审计
git status --short; git log --oneline -5
adb devices -l                              # 目前为空；实机接入后使用
```

工具链由环境变量提供：`ANDROID_HOME`（Platform 37 与 Build Tools 36.1.0）、JDK 17 的
`java/javac/jar/keytool`、Python 3。本地 AVD 在 `E:\ai\21\research\avd`（`SlateTest`，
x86_64 API 36.1，3 GiB RAM，6 GiB data，1440×960@240dpi，software GPU），启动前设
`ANDROID_AVD_HOME=E:\ai\21\research\avd`，模拟器可执行文件在 `%ANDROID_HOME%\emulator\emulator.exe`。
当前没有运行中的模拟器。

## 硬约束

1. **先读再改**：改文件前用读取工具看当前内容；重要改动前跑一次 `git status` 和测试基线。
2. **构建与测试门禁**：任何纳入主干的改动至少通过 `python tools/build.py` 与
   `python tools/test.py <目录样本>`。涉及界面/设备行为的改动还须 AVD 或 Y900 实测并留证据。
3. **不破坏发布链**：`.cache/local.p12` 是本地测试签名密钥（勿提交、勿外传、勿删除；
   v0.1.0、v0.2.0 与 v0.3.0 都用它签名，删掉或更换将无法覆盖安装保留数据）。发布需同步更新版本号、
   `NOTICE.md`、`README.md`、`docs/NOTES.md`、标签、Release 附件与校验值；已发布附件不静默替换。
4. **许可证与上游红线**：继续遵守 GPL-3.0-or-later 与上游 `docs/UPSTREAM-TRADEMARKS.md`；
   APK 内保留 `assets/SlatePort-NOTICE.md`、`assets/NOTICES.txt`；不提交 Apple 固件、解密
   产物、密钥、账户数据或设备日志；`research/` 是工作区证据，不属于仓库，严禁提交其中大文件。
5. **补丁锚点**：`tools/build.py` 的 `sub()` 要求锚点在上游文件中恰好出现一次。升级上游时
   逐条核对并说明每条补丁在新版是否仍必要，禁止用模糊匹配掩盖漂移。
6. **事实边界**：未在真机/模拟器验证的结论标注「待验证」，已知限制以 `docs/NOTES.md` 为准。
7. **文档语言**：仓库文档与任务日志用简体中文；代码标识符、命令、路径、错误串保持原样。
8. **双向信息对称**：与 GPT 的协作不靠口头转述。关键上下文写入任务卡/`docs/HANDOVER.md`/提交，
   把构建与测试的真实输出、失败分支、用户最新要求同步给 GPT；GPT 的方案、提醒和反对意见
   也要原文要点记入任务日志并体现在后续计划中。给 GPT 留出充分推理时间，不催它仓促输出。
9. **不把用户已取消的事项排回计划**：键盘按键/功能键接管、双指滚动、文件传输、
   ChatGPT 登录验证与代理转接均已明确不做或不在 GPT 攻坚范围，详见 `docs/HANDOVER.md` §7.2.2。
   **macOS Apple ID/iCloud/App Store 登录适配已由用户另行交给大总管**（GPT 因安全审查不做，不属取消项）；
   当前 iauth 仅适用 iOS 来宾，macOS 原生移植尚未完成。派单和写路线图前先核对 §7.2.2；
   升级上游时如相关旧补丁已失效，直接移除并沿用上游原生行为，不重写、不新增键盘修复。
10. **GitHub 发布文案（用户 2026-12-26 明确）**：措辞像正常软件更新日志，简洁、克制，只写用户可感知的更新结论、修复项、下载与校验；不写 AI 腔、不铺陈内部过程或调试流水账、不自我评价。

## 上游与参考树

- 构建只使用 `.cache/source.zip`（v0.12.0 标签源码，SHA-256 `9f4b2198…ccc2f`）与
  `.cache/engine.apk`（v0.12.0 官方 APK，SHA-256 `3990d036…sada8`），两者由 `build.py` 校验。
- `E:\ai\21\upstream-idroid`：浅克隆的上游 main，当前 HEAD `a576161`（2026-12-25 15:30 +0800）。
- `E:\ai\21\research\iDroid-efeddd5941aee0328b7cb70bcfdb78303b33244f` 与
  `research\beta-source.zip`：上游较新的快照（对应 beta APK `0.12.0-281-gefeddd59`），仅作升级研究。
- 2026-12-25 接管审计：`build.py` 原有 18 条字面 `sub` 锚点在 v0.12.0 中 18/18 唯一匹配；在
  `efeddd5` 与 `a576161` 中均为 15/18，3 条失败全部位于 `MainActivity.java` 的输入设备监听
  区域；同时上游新版已原生加入 `macControls.inputDeviceRemoved(id)`。升级时须重写该部分补丁。
  v0.3.0 新增 3 条 `Device.java`/`MacDesktop.java` 锚点后，固定源码上 `overlay_audit.py` 报告 21/21 唯一匹配。
- **TASK-001 本地 beta 构建基线已并入主线（2026-12-25，opt-in，不改变默认发布）**：
  设置 `SLATEPORT_BETA_DIR` 为含 `beta-source.zip` + `beta.apk`（哈希、修订见 `tools/build.py`）的目录后，
  `tools/build.py` 以 iDroid beta `0.12.0-281-gefeddd59`（`efeddd5…`）构建实验 APK；未设置时仍用 v0.12.0。
  TASK-001 当时在 0.3.0/300 下验证 beta 构建两次 SHA-256 均为 `52eab3bd…0e32`、68 项单测与 APK 结构检查通过；
  v0.4.0 增加了控制台/更新器与 UI 后该旧哈希自然不再适用，beta 路径的可构建性未重新验证（新增 `--p-cores`/帮助文案等
  beta 替换锚点需重跑）。**尚未在 Y900 实机验证 beta 引擎，也未作为公开版本发布。**
