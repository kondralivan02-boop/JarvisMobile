#!/usr/bin/env python3
"""CELL-05.4: fail-closed *static* compatibility snapshot, not an Android test.

Usage: python3 cell-research/android-memory/contract_guard.py \
  --jarvis-root /path/to/EXACT/checkout --snapshot ui_target_gate_20261012
Exit 0 only if each pinned Git blob and minimal call-site invariants match.
"""
import argparse
import hashlib
import json
from pathlib import Path

LEDGER = "app/src/main/java/io/jarvis/mobile/agent/runtime/TaskEvidenceLedger.kt"
ACTION = "app/src/main/java/io/jarvis/mobile/agent/Action.kt"
LOCAL_EVIDENCE = "app/src/main/java/io/jarvis/mobile/diagnostics/LocalActionEvidence.kt"
VOICE_TRACE = "app/src/main/java/io/jarvis/mobile/diagnostics/VoiceTaskTrace.kt"
VOICE = "app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt"
CLOUD = "app/src/main/java/io/jarvis/mobile/agent/AgentOrchestrator.kt"
GRADLE = "app/build.gradle.kts"

BASE = {
    LEDGER: "6142f2da02d22c8a4d35463eb0582e227988c847",
    ACTION: "6f61c352e61bfbd175dc8750dc243c546909ed2d",
    LOCAL_EVIDENCE: "855a5d04ed8ff2b032c05e55b0e012d03cb9abd1",
    VOICE_TRACE: "c02be771ace32cf3676cd44d82bb8da72b2fa796",
    GRADLE: "5d62a814e7e6eabe9cf8ead8dee3ae2dcae81643",
}
SNAPSHOTS = {
    "cell05_3": dict(BASE, **{
        VOICE: "bae02d31f6a2d8488da756518c1bb846b74a3758",
        CLOUD: "0d4690177413dd65abad96dc441603949a637d44",
    }),
    "ui_target_gate_20261012": dict(BASE, **{
        VOICE: "8acfc8be4e88a33268cb592f18ad7880b513397e",
        CLOUD: "5e1c3af2c9a15b7dbad1bd5249b19e7c330f6551",
    }),
}

def git_blob_sha(data: bytes) -> str:
    return hashlib.sha1(b"blob " + str(len(data)).encode() + b"\x00" + data).hexdigest()

def audit(root: Path, expected: dict[str, str]) -> dict:
    errors = []
    files = {}
    decoded = {}
    for relative, sha in expected.items():
        try:
            data = (root / relative).read_bytes()
            decoded[relative] = data.decode("utf-8")
            actual = git_blob_sha(data)
            files[relative] = {"expected": sha, "actual": actual}
            if actual != sha:
                errors.append(f"CHANGED_BLOB:{relative}")
        except (OSError, UnicodeError):
            files[relative] = {"expected": sha, "actual": None}
            errors.append(f"UNREADABLE:{relative}")

    # These assertions are NOT an AST/type checker. Pinned blob equality is
    # mandatory: a textual match alone can never authorize integration.
    if LEDGER in decoded:
        src = decoded[LEDGER]
        for api in ("fun localResult(", "fun recordActionResult(", "val actionReceipts:"):
            if api not in src:
                errors.append(f"MISSING_LEDGER_CONTRACT:{api}")
    if ACTION in decoded:
        src = decoded[ACTION]
        for name in ("data class SetFlashlight(", "data class SetVolume("):
            if name not in src:
                errors.append(f"MISSING_ACTION:{name}")
    if VOICE in decoded:
        src = decoded[VOICE]
        if src.count("TaskEvidenceLedger.localResult(") != 2:
            errors.append("VOICE_LOCAL_CALLSITE_DRIFT")
        if "LabEvidenceReceiptPort" in src or "cellresearch" in src:
            errors.append("VOICE_ALREADY_HAS_CELL_HOOK")
    if CLOUD in decoded:
        src = decoded[CLOUD]
        if src.count("TaskEvidenceLedger.recordActionResult(") != 1:
            errors.append("CLOUD_CALLSITE_DRIFT")
        if "LabEvidenceReceiptPort" in src or "cellresearch" in src:
            errors.append("CLOUD_ALREADY_HAS_CELL_HOOK")
    if GRADLE in decoded:
        src = decoded[GRADLE]
        for required in ('applicationIdSuffix = ".lab"',
                         'labOwnerDeviceSha256', 'labOwnerAccountSha256'):
            if required not in src:
                errors.append(f"MISSING_LAB_CONSTRAINT:{required}")
    return {"status": "STATIC_PIN_MATCH" if not errors else "BLOCKED_DRIFT",
            "checked_files": files, "errors": errors,
            "meaning": "Pinned source identity and selected call-site text only; NOT Android build/device verification"}

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jarvis-root", type=Path, default=Path("."))
    parser.add_argument("--snapshot", choices=tuple(SNAPSHOTS), required=True)
    args = parser.parse_args()
    result = audit(args.jarvis_root, SNAPSHOTS[args.snapshot])
    result["snapshot"] = args.snapshot
    print(json.dumps(result, ensure_ascii=False, indent=2, sort_keys=True))
    return 0 if result["status"] == "STATIC_PIN_MATCH" else 1

if __name__ == "__main__":
    raise SystemExit(main())
