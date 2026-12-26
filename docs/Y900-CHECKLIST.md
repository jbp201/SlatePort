# Y900 13 真机回归清单

适用于联想拯救者 Y900 13（TB522FU，Android 17），基线为 SlatePort v0.5.1/501。对照同设备、同一桌面像素档、macOS 缩放、GPU 驱动、刷新率上限和操作步骤。记录 Android 显示模式及来宾最高请求刷新率。Y900 的 3840×2560 来宾缓冲区与 macOS 1920×1280（2× HiDPI）界面缩放可以同时成立。

## 覆盖安装

1. 确认目标设备和包名。用 SDK 的 `apksigner verify --print-certs` 核对已安装包与候选包的证书 SHA-256。签名不一致时停止。
2. 先保存工作。可从苹果菜单正常关机，或在机主确认没有待保存工作后，从 SlatePort 控制台选择「关闭 macOS」。后者会直接结束会话。来宾退出后，用 `adb -s <设备> install -r <APK>` 覆盖安装。保留应用数据，不卸载、不清数据。
3. 核对版本、启动页分辨率档和性能浮层偏好。启动既有 macOS，验证本地登录及预先约定的测试状态。记录实际检查的项目；原窗口在关机后是否重开由 macOS 决定。

## 会话与输入

1. macOS 运行时按 Android 返回，确认回到启动页，再点「启动 macOS」。重复三次。用 `adb shell dumpsys activity activities` 记录 SlatePort 的 `ActivityRecord`，按父进程筛选 `libikernel.so` 确认来宾 PID。v0.5.2 的正常往返应复用两个 Activity，来宾 PID 应保持。
2. 再用 Android Home 和最近任务离开并回来。画面恢复后，展开控制栏并选「控制台 → 返回启动页」。再次进入 macOS 时，控制栏应收起，按一次 Android 返回即可回到启动页。
3. 登录后等菜单栏和窗口加载完成。展开顶部控制栏，点「显示桌面」，检查窗口移开。再点一次，原有窗口应恢复。记下是否自定义了 macOS 的 F11 快捷键。
4. 用计算器或其他约定的测试窗口验证触控、触控板和实体键盘。逐项记下用到的设备与动作，无法远程验证的实体输入单独记录。

## 界面与显示诊断

1. 从启动页和 macOS 顶部控制栏打开控制台。打开「性能与资源」后快速返回，并在返回过程关闭、立即重开。核对标题和操作区可见可点，无残留透明或位移。
2. 在「关闭 macOS」确认页点「取消」，再重复并使用系统返回。两次都应回到控制台，来宾继续运行。检查返回和关闭按钮实测点击区域至少 48 dp，长文本能换行。
3. 从会话控制台打开「显示连接状态」，核对面板连接、最近画面尺寸、画面路径、来宾最高请求和 Android 活动模式。点「重新读取」，然后返回。该页只在打开和手动重新读取时采集。
4. 记录当前系统字号与动画设置。大字号下检查关键按钮可点、无裁剪、两组操作纵排；关闭系统动画时检查页面直接呈现。用已有不同配置或独立测试环境检查，别改目标设备全局设置。未覆盖的配置单独记录。

## 性能

1. 在两版均开启浮层，关控制台和控制栏，等画面稳定。用 `adb shell dumpsys gfxinfo io.github.jbp201.slateport reset` 重置统计，静置 15 秒，读取同服务的 `Total frames rendered` 和 `Janky frames`。重复三轮；加测关闭浮层的对照并恢复原设置。
2. 如果场景和输入可重复，另录固定时长的窗口拖动，记录浮层的 `Deliv` 值及 GPU/面板路径。分别记安卓视图绘制数和来宾交付帧率。浮层 `Mode`/`Req` 即开头约定的 Android 显示模式与来宾最高请求刷新率。
3. 只保存脱敏数值和目标应用的界面证据。出现锁屏、签名不符、疑似数据丢失、明显过热或会话崩溃时停止相关步骤。真实账户、购买和 iCloud 操作不在这份清单的测试范围内。

### CPU 计时对比（`tools/y900_cpu.py`）

启动并登录 macOS 后，等桌面稳定，按开头约定的同一设备、同一场景与设置连续测三轮，每轮 10 秒。用 Windows PowerShell 以 UTF-8 无 BOM 保存 `adb shell ps -A -o PID,PPID,TIME+,NAME,COMM` 快照，并只保留目标 app 相关行（避免 PowerShell 5.1 的 `>` 与 `Out-File -Encoding utf8` 写出 UTF-16LE 或带 BOM 的文件）：

```powershell
$enc = [Text.UTF8Encoding]::new($false)
$dir = (Get-Location).Path
$ps = 'ps -A -o PID,PPID,TIME+,NAME,COMM | grep -F -e PID -e io.github.jbp201.slateport -e libikernel.so -e libgpuhost.so'
for ($r = 1; $r -le 3; $r++) {
  [IO.File]::WriteAllText((Join-Path $dir "cpu-r$r-before.txt"), ((adb shell $ps) -join "`n") + "`n", $enc)
  $t0 = Get-Date
  Start-Sleep -Seconds 10
  [IO.File]::WriteAllText((Join-Path $dir "cpu-r$r-after.txt"), ((adb shell $ps) -join "`n") + "`n", $enc)
  $seconds = ((Get-Date) - $t0).TotalSeconds
  python tools/y900_cpu.py "cpu-r$r-before.txt" "cpu-r$r-after.txt" $seconds
}
```

- 多设备时给 `adb` 加 `-s <设备>`；`SECONDS` 必须填两次采集完成之间实测的秒数（如上式），不要固定写 10，三轮各记实测秒数与 host、libikernel.so、libgpuhost.so、total。
- 单核口径：同 PID、PPID、NAME（及 COMM）的进程累计 CPU 差值 ÷ 实测秒数 × 100，三组或 total 超过 100% 属正常；只在单侧出现或身份不一致的进程不计，两次都无 `libgpuhost.so` 显示「缺少数据」而非 0。
- `[storagekitd]` 与 `[diskarbitration]`/`[diskarbitrationd]` 只作为 `libikernel.so` 组内的子项输出，仅作 APFS 细分参考，不重复计入 total，也不与三组相加。
- 原始快照和输出只留本地，不上传、不提交；快照已只保留目标 app 进程行，不记录账户、文档名等用户隐私。
