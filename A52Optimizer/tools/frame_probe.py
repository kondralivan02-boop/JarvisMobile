#!/usr/bin/env python3
"""Analyze Android HWUI framestats for a target app without root or extra app permissions.

This tool cannot measure GPU utilization or prove the cause of missed frames.
The frame timing information belongs to the target app's HWUI pipeline,
not to the A52 Optimizer process.
"""
from __future__ import annotations
import argparse
import csv
import json
import math
from pathlib import Path
import re
import subprocess
import sys
import time
from dataclasses import dataclass
from datetime import datetime
from typing import Optional

PKG = "com.openai.chatgpt"
NS_PER_MS = 1_000_000
REQUIRED = ("Flags", "IntendedVsync", "FrameCompleted")

@dataclass(frozen=True)
class Frame:
    intended_ns: int
    completed_ns: int
    def duration_ms(self) -> float:
        return (self.completed_ns - self.intended_ns) / NS_PER_MS

def parse_framestats(contents: str) -> tuple[list[Frame], dict[str, int]]:
    """Read CSV enclosed by ---PROFILEDATA--- in dumpsys gfxinfo framestats."""
    frames: list[Frame] = []
    stats = {"invalid": 0, "flagged": 0, "duplicates": 0, "blocks": 0}
    inside = False
    header: Optional[list[str]] = None
    seen: set[tuple[int, int]] = set()
    for raw in contents.splitlines():
        line = raw.strip()
        if line == "---PROFILEDATA---":
            if inside:
                inside = False
            else:
                inside = True
                stats["blocks"] += 1
            header = None
            continue
        if not inside or not line:
            continue
        try:
            row = next(csv.reader([line]))
        except csv.Error:
            stats["invalid"] += 1
            continue
        if header is None:
            header = [v.strip() for v in row]
            if any(name not in header for name in REQUIRED):
                raise ValueError("Неизвестный формат framestats: нет полей " + ", ".join(REQUIRED))
            continue
        if len(row) != len(header):
            stats["invalid"] += 1
            continue
        cells = dict(zip(header, row))
        try:
            flags = int(cells["Flags"])
            intended = int(cells["IntendedVsync"])
            completed = int(cells["FrameCompleted"])
        except (ValueError, KeyError):
            stats["invalid"] += 1
            continue
        if flags != 0:
            stats["flagged"] += 1
            continue
        # Unfinished HWUI timestamps use the signed 64-bit sentinel.
        if intended <= 0 or completed <= intended or completed >= (1 << 63) - 1:
            stats["invalid"] += 1
            continue
        key = (intended, completed)
        if key in seen:
            stats["duplicates"] += 1
            continue
        seen.add(key)
        frames.append(Frame(intended, completed))
    frames.sort(key=lambda f: f.intended_ns)
    return frames, stats

def percentile(values: list[float], fraction: float) -> float:
    """Nearest-rank percentile; stable for small sample sizes."""
    if not values:
        raise ValueError("No samples")
    return sorted(values)[max(0, math.ceil(len(values) * fraction) - 1)]

def analyze_text(contents: str, refresh_hz: float) -> dict:
    if not 30 <= refresh_hz <= 240:
        raise ValueError("Частота дисплея должна быть в пределах 30..240 Гц")
    frames, skipped = parse_framestats(contents)
    if not frames:
        raise ValueError("Нет пригодных кадров. Убедитесь, что ChatGPT был открыт и вывод gfxinfo содержит ---PROFILEDATA---.")
    durations = [f.duration_ms() for f in frames]
    budget = 1000.0 / refresh_hz
    slow = sum(value > budget for value in durations)
    severe = sum(value > 2 * budget for value in durations)
    frozen = sum(value > 700 for value in durations)
    return {
        "source": "adb dumpsys gfxinfo framestats (HWUI), not Perfetto FrameTimeline",
        "refresh_hz_assumed": refresh_hz,
        "frame_budget_ms": round(budget, 3),
        "frames": len(durations),
        "slow_pipeline_frames": slow,
        "over_2_budgets": severe,
        "over_700_ms": frozen,
        "slow_pipeline_percent": round(slow * 100 / len(durations), 2),
        "p50_ms": round(percentile(durations, 0.50), 2),
        "p95_ms": round(percentile(durations, 0.95), 2),
        "p99_ms": round(percentile(durations, 0.99), 2),
        "max_ms": round(max(durations), 2),
        "largest_frames_ms": [round(x, 2) for x in sorted(durations, reverse=True)[:5]],
        "skipped_rows": skipped,
        "interpretation": (
            "Время от IntendedVsync до FrameCompleted показывает длительность конвейера HWUI, "
            "но не FPS экрана и не чистое время GPU или CPU. "
            "По этому отчёту нельзя определить виновника (CPU/GPU/SurfaceFlinger). "
            "Для точной атрибуции нужен Perfetto FrameTimeline."
        ),
    }

def run_adb(adb: str, args: list[str], timeout: int = 20) -> str:
    result = subprocess.run([adb, *args], text=True, capture_output=True, timeout=timeout, check=False)
    if result.returncode != 0:
        raise RuntimeError(f"ADB failed ({result.returncode}): {result.stderr.strip() or result.stdout.strip()}")
    return result.stdout

def detect_hz(adb: str) -> float:
    # System setting is not proof of effective refresh rate during capture.
    for setting in ("peak_refresh_rate", "min_refresh_rate"):
        try:
            output = run_adb(adb, ["shell", "settings", "get", "system", setting]).strip()
            value = float(output)
            if 30 <= value <= 240:
                return value
        except (ValueError, RuntimeError, subprocess.TimeoutExpired):
            continue
    raise RuntimeError("Не удалось определить частоту дисплея. Укажите --hz 60 или --hz 90 вручную.")

def capture(adb: str, package: str, seconds: int, hz: Optional[float], output_dir: Path) -> tuple[Path, Path]:
    if not re.fullmatch(r"[a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z][a-zA-Z0-9_]*)+", package):
        raise ValueError("Некорректное имя Android-пакета")
    if not 2 <= seconds <= 120:
        raise ValueError("Длительность: от 2 до 120 секунд")
    if not run_adb(adb, ["devices"]).splitlines()[1:]:
        raise RuntimeError("Нет устройств ADB. Проверьте USB-отладку и подтверждение на телефоне.")
    if "package:" not in run_adb(adb, ["shell", "pm", "path", package]):
        raise RuntimeError(f"Приложение {package} не найдено на устройстве")
    selected_hz = hz if hz is not None else detect_hz(adb)
    if not 30 <= selected_hz <= 240:
        raise ValueError("Частота дисплея должна быть в пределах 30..240 Гц")
    print("Подготовь ChatGPT к сценарию: генерация ответа или открытие редактора.")
    input("Нажми Enter на ПК, затем сразу воспроизведи микрофриз на телефоне... ")
    run_adb(adb, ["shell", "dumpsys", "gfxinfo", package, "reset"])
    print(f"Сбор кадров {seconds} с. Не возвращайся в A52 Optimizer до окончания.")
    time.sleep(seconds)
    raw = run_adb(adb, ["shell", "dumpsys", "gfxinfo", package, "framestats"], timeout=40)
    report = analyze_text(raw, selected_hz)
    report["package"] = package
    report["refresh_rate_note"] = (
        "Hz задан вручную" if hz is not None else
        "Hz прочитан из настройки peak/min_refresh_rate; фактическая частота может отличаться"
    )
    output_dir.mkdir(parents=True, exist_ok=True)
    stamp = datetime.now().strftime("%Y%m%d_%H%M%S")
    path = output_dir / f"framestats_{stamp}.txt"
    result_path = output_dir / f"framestats_{stamp}_report.json"
    path.write_text(raw, encoding="utf-8")
    result_path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return path, result_path

def main(argv: Optional[list[str]] = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    subs = parser.add_subparsers(dest="cmd", required=True)
    ap = subs.add_parser("analyze", help="Analyze existing dumpsys gfxinfo framestats text")
    ap.add_argument("input", type=Path)
    ap.add_argument("--hz", type=float, required=True, help="60/90; use actual screen refresh rate")
    cp = subs.add_parser("capture", help="Record a short scenario from an ADB-connected phone")
    cp.add_argument("--adb", default="adb", help="Path to Android platform-tools adb")
    cp.add_argument("--package", default=PKG)
    cp.add_argument("--seconds", type=int, default=10)
    cp.add_argument("--hz", type=float, default=None)
    cp.add_argument("--output-dir", type=Path, default=Path("frame_results"))
    args = parser.parse_args(argv)
    try:
        if args.cmd == "analyze":
            result = analyze_text(args.input.read_text(encoding="utf-8", errors="replace"), args.hz)
        else:
            raw_path, report_path = capture(args.adb, args.package, args.seconds, args.hz, args.output_dir)
            print(f"Исходная трасса: {raw_path}\nОтчёт: {report_path}")
            result = json.loads(report_path.read_text(encoding="utf-8"))
    except (OSError, ValueError, RuntimeError, subprocess.TimeoutExpired, EOFError) as exc:
        print(f"ОШИБКА: {exc}", file=sys.stderr)
        return 2
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
