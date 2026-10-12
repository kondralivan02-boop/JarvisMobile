"""Compile exact research/ledger blobs into androidTest only, never production."""
from pathlib import Path
import subprocess

GATE = Path(__file__).resolve().parent
REPO = GATE.parents[1]
CELL = "a0f809afad99e8a3098df7eda86985d0afedca03"
JARVIS = "3b6f51bc741634633671c57396d73cdcd5c52de2"
OUT = GATE / "build/generated/pinned"
sources = [(CELL, "cell-research/android-memory/src/" + name + ".kt") for name in (
    "ExperienceJournal", "JarvisReceiptMapper", "AcceptedReceiptBridge",
    "BoundedExperienceWriter", "LabEvidenceReceiptPort")]
sources += [(CELL, "cell-research/android-memory/android/" + name + ".kt")
            for name in ("LabExperienceFactory", "LabExperienceRuntime")]
sources += [(JARVIS, "app/src/main/java/io/jarvis/mobile/" + name + ".kt") for name in (
    "agent/Action", "diagnostics/LocalActionEvidence", "diagnostics/VoiceTaskTrace",
    "agent/runtime/TaskEvidenceLedger")]
# Gather everything before writing: unavailable objects fail compilation closed.
blobs = [(Path(name).name, subprocess.check_output(
    ["git", "-C", str(REPO), "show", sha + ":" + name])) for sha, name in sources]
OUT.mkdir(parents=True, exist_ok=True)
expected = {name for name, _ in blobs}
for stale in OUT.glob("*.kt"):
    if stale.name not in expected:
        stale.unlink()
for name, data in blobs:
    (OUT / name).write_bytes(data)
print("Pinned androidTest sources: CELL=" + CELL + " JARVIS=" + JARVIS)
