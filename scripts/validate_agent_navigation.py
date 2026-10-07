#!/usr/bin/env python3
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
orch = (
    ROOT
    / "app/src/main/java/io/jarvis/mobile/agent/AgentOrchestrator.kt"
).read_text(encoding="utf-8")

errors = []

def require(ok: bool, message: str) -> None:
    if not ok:
        errors.append(message)

require("var previousAction: Action? = null" in orch,
        "Agent must track the previously executed action")
require("isRedundantOpenApp" in orch,
        "Agent must detect immediate duplicate app relaunches")
require("SKIPPED_DUPLICATE_OPEN_APP" in orch,
        "Duplicate app relaunch must be explicit in diagnostics")
require("previousAction = action" in orch,
        "Previous action must advance only after real execution")
require("executedActions += 1" in orch,
        "Real Android action budget accounting must remain present")

require("appLaunchVerified" in orch,
        "App launch must be verified against the observed Accessibility screen")
require("UNVERIFIED_APP_OPEN:" in orch,
        "Unverified app launch must be explicit in diagnostics")
require("screenSummary = screenSummary" in orch,
        "Duplicate open-app suppression must use the current observed screen")
if errors:
    print("AGENT NAVIGATION CONTRACT: FAIL")
    for item in errors:
        print(" - " + item)
    sys.exit(1)

print("AGENT NAVIGATION CONTRACT: PASS")
