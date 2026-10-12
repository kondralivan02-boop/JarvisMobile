#!/usr/bin/env python3
"""Capture bounded Android Perfetto FrameTimeline traces over ADB (no root)."""
from __future__ import annotations
import argparse
from datetime import datetime
import json
from pathlib import Path
import re
import secrets
import subprocess
import sys

PACKAGE = "com.openai.chatgpt"
REMOTE_DIR = "/data/misc/perfetto-traces"
SCENARIOS = ("idle", "reply", "editor")
MAX_SECONDS = 30

def make_config(seconds: int, package: str = PACKAGE) -> str:
    if not 3 <= seconds <= MAX_SECONDS:
        raise ValueError("Длительность записи должна быть от 3 до 30 секунд")
    if not re.fullmatch(r"[a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z][a-zA-Z0-9_]*)+", package):
        raise ValueError("Некорректное имя Android-пакета")
    return f'''duration_ms: {seconds * 1000}
buffers {{ size_kb: 16384 fill_policy: RING_BUFFER }}
buffers {{ size_kb: 4096 fill_policy: RING_BUFFER }}
data_sources {{
  config {{
    name: "android.surfaceflinger.frametimeline"
    target_buffer: 0
  }}
}}
data_sources {{
  config {{
    name: "linux.ftrace"
    target_buffer: 0
    ftrace_config {{
      ftrace_events: "sched/sched_switch"
      ftrace_events: "sched/sched_wakeup"
      ftrace_events: "power/cpu_frequency"
      atrace_categories: "gfx"
      atrace_categories: "view"
      atrace_categories: "wm"
      atrace_categories: "input"
      atrace_apps: "{package}"
    }}
  }}
}}
data_sources {{
  config {{
    name: "linux.process_stats"
    target_buffer: 1
    process_stats_config {{ scan_all_processes_on_start: true }}
  }}
}}
'''

def adb_call(adb: str, serial: str | None, command: list[str],
             *, input_text: str | None = None, timeout: int = 25) -> str:
    args = [adb] + (["-s", serial] if serial else []) + command
    result = subprocess.run(args, input=input_text, text=True,
                            capture_output=True, timeout=timeout, check=False)
    if result.returncode != 0:
        details = (result.stderr or result.stdout).strip()[:1200]
        raise RuntimeError(f"ADB: {' '.join(command[:3])} ({result.returncode}): {details}")
    return result.stdout

def select_device(adb: str, requested: str | None) -> str:
    output = adb_call(adb, None, ["devices"], timeout=15)
    authorized = []
    problems = []
    for line in output.splitlines()[1:]:
        parts = line.split()
        if len(parts) < 2:
            continue
        if parts[1] == "device":
            authorized.append(parts[0])
        elif parts[1] in ("unauthorized", "offline"):
            problems.append(parts[1])
    if requested:
        if requested not in authorized:
            raise RuntimeError("Указанное устройство не подтверждено в ADB: " + requested)
        return requested
    if len(authorized) != 1:
        raise RuntimeError("Нужно ровно одно подтверждённое ADB-устройство. "
                           "Если устройств несколько, укажи --serial. "
                           "Состояния недоступных: " + ", ".join(problems))
    return authorized[0]

def capture(adb: str, serial: str | None, scenario: str, seconds: int,
            output_dir: Path, *, prompt: bool = True) -> tuple[Path, Path]:
    if scenario not in SCENARIOS:
        raise ValueError("Неизвестный сценарий")
    config = make_config(seconds)
    device = select_device(adb, serial)
    if "package:" not in adb_call(adb, device, ["shell", "pm", "path", PACKAGE]):
        raise RuntimeError("Пакет ChatGPT не установлен под именем " + PACKAGE)
    model = adb_call(adb, device, ["shell", "getprop", "ro.product.model"]).strip()
    version = adb_call(adb, device, ["shell", "getprop", "ro.build.version.release"]).strip()
    if prompt:
        print("Сценарий:", {"idle":"не трогать экран", "reply":"генерация ответа",
                            "editor":"открытие редактора"}[scenario])
        input("Подготовь телефон и нажми Enter на ПК для начала записи... ")
    remote = REMOTE_DIR + "/a52_frames_" + secrets.token_hex(8) + ".perfetto-trace"
    output_dir.mkdir(parents=True, exist_ok=True)
    stamp = datetime.now().strftime("%Y%m%d_%H%M%S")
    local = output_dir / f"perfetto_{scenario}_{stamp}_{secrets.token_hex(3)}.perfetto-trace"
    partial = local.with_name(local.name + ".partial")
    try:
        adb_call(adb, device, ["shell", "perfetto", "--txt", "-c", "-",
                              "-o", remote], input_text=config, timeout=seconds + 60)
        adb_call(adb, device, ["pull", remote, str(partial)], timeout=75)
        if not partial.is_file() or partial.stat().st_size < 128:
            raise RuntimeError("Трасса не загружена или подозрительно мала")
        partial.replace(local)
    finally:
        try:
            adb_call(adb, device, ["shell", "rm", "-f", remote], timeout=12)
        except (OSError, RuntimeError, subprocess.TimeoutExpired):
            print("Предупреждение: временная трасса могла остаться на телефоне: "
                  + remote, file=sys.stderr)
        try:
            if partial.exists(): partial.unlink()
        except OSError:
            print("Предупреждение: локальная временная трасса не удалена: " + str(partial), file=sys.stderr)
    metadata = {
        "scenario": scenario,
        "capture_duration_seconds_requested": seconds,
        "model": model,
        "android": version,
        "package": PACKAGE,
        "trace_bytes": local.stat().st_size,
        "trace_file": local.name,
        "inspection": "NOT_ANALYZED: capture does not guarantee FrameTimeline events",
        "privacy": "System trace may reveal other app and process activity; keep private.",
    }
    info = local.with_name(local.name + ".json")
    info.write_text(json.dumps(metadata, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return local, info

def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--scenario", choices=SCENARIOS, required=True)
    p.add_argument("--seconds", type=int, default=12)
    p.add_argument("--adb", default="adb", help="ADB executable or path")
    p.add_argument("--serial", default=None, help="ADB serial when more than one phone is connected")
    p.add_argument("--output-dir", type=Path, default=Path("frame_results"))
    args = p.parse_args(argv)
    try:
        trace, info = capture(args.adb, args.serial, args.scenario, args.seconds, args.output_dir)
        print(f"СОХРАНЕНО: {trace}\nМетаданные: {info}")
        print("Открой трассу в https://ui.perfetto.dev и проверь FrameTimeline.")
        return 0
    except (OSError, ValueError, RuntimeError, EOFError, subprocess.TimeoutExpired) as e:
        print("ОШИБКА: " + str(e), file=sys.stderr)
        return 2

if __name__ == "__main__":
    raise SystemExit(main())
