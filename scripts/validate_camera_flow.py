#!/usr/bin/env python3
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]

engine = (
    ROOT
    / "app/src/main/java/io/jarvis/mobile/agent/ActionEngine.kt"
).read_text(encoding="utf-8")

safety = (
    ROOT
    / "app/src/main/java/io/jarvis/mobile/agent/ActionSafetyPolicy.kt"
).read_text(encoding="utf-8")

client = (
    ROOT
    / "app/src/main/java/io/jarvis/mobile/openai/OpenAiClient.kt"
).read_text(encoding="utf-8")

errors = []

def require(ok: bool, message: str) -> None:
    if not ok:
        errors.append(message)

require('"camera shutter"' in safety and '"shutter"' in safety and '"capture"' in safety,
        "Camera shutter/capture taps must require explicit confirmation")
require('"сфотограф"' in safety and '"затвор"' in safety,
        "Russian camera capture labels must require explicit confirmation")
require("tapWithContext(action)" in engine,
        "Tap execution must preserve target context")
require("Tap OK | target=" in engine,
        "Tap results must expose the observed target descriptor")
require("camera shutter" in client and "take-photo" in client,
        "Planner must understand successful camera shutter taps")
require("do not request another tap" in client,
        "Planner must stop after a successful single-photo shutter tap")
require("do not request open_app for the same app again" in client,
        "Planner must avoid immediate duplicate app relaunches")

if errors:
    print("CAMERA FLOW CONTRACT: FAIL")
    for item in errors:
        print(" - " + item)
    sys.exit(1)

print("CAMERA FLOW CONTRACT: PASS")
