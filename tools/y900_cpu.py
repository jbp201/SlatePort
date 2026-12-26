# SPDX-License-Identifier: GPL-3.0-or-later
"""离线统计两段 Y900 真机 ps 快照之间的单核 CPU 占用。

用法:
    python tools/y900_cpu.py BEFORE.txt AFTER.txt SECONDS

BEFORE.txt、AFTER.txt 是 `adb shell ps -A -o PID,PPID,TIME+,NAME[,COMM]` 的原始输出
（4 列或 5 列均可），SECONDS 是两次采样之间的间隔秒数。TIME+ 是进程累计 CPU 时间；
只有两份快照中 PID、PPID、NAME（以及采集到时的 COMM）都相同的进程才按差值相加，
再除以采样间隔得到单核百分比，三组合计可以超过 100%。只出现一次或身份不一致的进程不计。
统计范围是宿主 io.github.jbp201.slateport 及其后代中的 libikernel.so 与 libgpuhost.so。
两份快照都带 COMM 列时，额外列出 [storagekitd]、[diskarbitration]、[diskarbitrationd]
三个子项；子项只是 libikernel.so 组内进程的细分，不重复计入 total_percent。
"""
import sys
from pathlib import Path

HOST = "io.github.jbp201.slateport"
GUEST = "libikernel.so"
GPU = "libgpuhost.so"
GROUPS = ("host", GUEST, GPU)
COMMS = ("[storagekitd]", "[diskarbitration]", "[diskarbitrationd]")


class Snapshot(dict):
    has_comm = False


def _seconds(token):
    parts = token.split(":")
    if not 2 <= len(parts) <= 3:
        raise ValueError("bad TIME+ value")
    total = 0.0
    for i, part in enumerate(parts):
        if i == len(parts) - 1:
            total = total * 60 + float(part)
        else:
            total = total * 60 + int(part)
    return total


def parse(text):
    """Parse one ps snapshot into {pid: (ppid, cpu_seconds, name, comm_or_None)}."""
    snap = Snapshot()
    for line in text.splitlines():
        fields = line.strip().split(None, 4)
        if not fields:
            continue
        if fields[0] == "PID":
            snap.has_comm = "COMM" in fields
            continue
        if len(fields) not in (4, 5):
            raise ValueError("bad ps line")
        comm = fields[4].strip() if len(fields) == 5 else None
        if comm is not None:
            snap.has_comm = True
        snap[int(fields[0])] = (int(fields[1]), _seconds(fields[2]), fields[3].strip(), comm)
    return snap


def _not_comparable(reason, seconds):
    return {
        "comparable": False,
        "reason": reason,
        "seconds": seconds,
        "percent": {key: None for key in GROUPS},
        "status": {key: "changed" for key in GROUPS},
        "total_percent": None,
        "subitems": None,
        "matched": {key: 0 for key in GROUPS},
    }


def _descendants(snap, host):
    children = {}
    for pid, (ppid, _, _, _) in snap.items():
        children.setdefault(ppid, []).append(pid)
    found = {"host": [host], GUEST: [], GPU: []}
    seen = {host}
    todo = [host]
    while todo:
        parent = todo.pop()
        for child in children.get(parent, ()):
            if child in seen:
                continue
            seen.add(child)
            todo.append(child)
            name = snap[child][2]
            if name in (GUEST, GPU):
                found[name].append(child)
    return found


def summarize(before, after, seconds):
    """Return CPU percentages from two snapshots (raw text or parse() results)."""
    if isinstance(before, str):
        before = parse(before)
    if isinstance(after, str):
        after = parse(after)
    seconds = float(seconds)
    if seconds <= 0:
        raise ValueError("seconds must be positive")
    hosts_before = [pid for pid, proc in before.items() if proc[2] == HOST]
    hosts_after = [pid for pid, proc in after.items() if proc[2] == HOST]
    if len(hosts_before) != 1 or len(hosts_after) != 1:
        return _not_comparable("no unique host process", seconds)
    host = hosts_before[0]
    if host != hosts_after[0]:
        return _not_comparable("host process changed", seconds)
    groups_before = _descendants(before, host)
    groups_after = _descendants(after, host)
    if not groups_before[GUEST] or not groups_after[GUEST]:
        return _not_comparable("no guest (libikernel.so)", seconds)
    percent = {}
    status = {}
    deltas = {}
    matched = {}
    for key in GROUPS:
        paired = {}
        common = set(groups_before[key]) & set(groups_after[key])
        for pid in common:
            b = before[pid]
            a = after[pid]
            if b[0] != a[0] or b[2] != a[2] or b[3] != a[3]:
                continue
            if a[1] < b[1]:
                return _not_comparable("CPU time went backwards", seconds)
            paired[pid] = a[1] - b[1]
        deltas[key] = paired
        matched[key] = len(paired)
        if paired:
            percent[key] = sum(paired.values()) / seconds * 100
            status[key] = "ok"
        elif key == GPU and not groups_before[key] and not groups_after[key]:
            percent[key] = None
            status[key] = "missing"
        elif key == GPU:
            return _not_comparable("libgpuhost.so processes changed", seconds)
        elif key == GUEST:
            return _not_comparable("guest processes changed", seconds)
        else:
            return _not_comparable("host process changed", seconds)
    if all(status[key] == "ok" for key in GROUPS):
        total = sum(percent.values())
    else:
        total = None
    subitems = None
    if getattr(before, "has_comm", False) and getattr(after, "has_comm", False):
        subitems = {}
        for comm in COMMS:
            seen_before = any(before[pid][3] == comm for pid in groups_before[GUEST])
            seen_after = any(after[pid][3] == comm for pid in groups_after[GUEST])
            hits = [d for pid, d in deltas[GUEST].items() if before[pid][3] == comm]
            if hits:
                subitems[comm] = {"status": "ok", "percent": sum(hits) / seconds * 100}
            elif seen_before or seen_after:
                subitems[comm] = {"status": "changed", "percent": None}
    return {
        "comparable": True,
        "reason": None,
        "seconds": seconds,
        "percent": percent,
        "status": status,
        "total_percent": total,
        "subitems": subitems,
        "matched": matched,
    }


def _format(status, percent):
    if status == "ok":
        return f"{percent:.1f}%"
    if status == "missing":
        return "缺少数据"
    return "不可比"


def main(argv):
    if len(argv) != 4:
        print("用法: python tools/y900_cpu.py BEFORE.txt AFTER.txt SECONDS")
        return 2
    try:
        before = Path(argv[1]).read_text(encoding="utf-8")
        after = Path(argv[2]).read_text(encoding="utf-8")
        result = summarize(before, after, argv[3])
    except (OSError, ValueError) as exc:
        print(f"错误: {exc}")
        return 2
    if not result["comparable"]:
        print(f"不可比: {result['reason']}")
        return 1
    for key in GROUPS:
        print(f"{key}: {_format(result['status'][key], result['percent'][key])}")
    if result["total_percent"] is not None:
        total = _format("ok", result["total_percent"])
    elif "missing" in result["status"].values():
        total = _format("missing", None)
    else:
        total = _format("changed", None)
    print(f"total: {total}")
    for comm, item in (result["subitems"] or {}).items():
        print(f"  {GUEST}/{comm}: {_format(item['status'], item['percent'])}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
