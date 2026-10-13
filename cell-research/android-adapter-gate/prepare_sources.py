from pathlib import Path
import subprocess
GATE = Path(__file__).resolve().parent
REPO = GATE.parents[1]
SOURCES = [
    ("a0f809afad99e8a3098df7eda86985d0afedca03", "cell-research/android-memory/src/ExperienceJournal.kt"),
    ("dde9dfc5a72bf3a21daac4cd58ad19c63e03e33c", "cell-research/lab-memory-adapter/src/LabMemoryAdapter.kt"),
    ("373bfc1b86ec22b64f45dce371b6cc9dc4783fab", "cell-research/memory-contract-gate/src/MemoryContract.kt"),
    ("f367064e2bef2d5684d989b9ea5f12612cba3133", "cell-research/lab-integration-harness/tests/AdapterMemoryContract.kt"),
]
blobs = [(Path(p).name, subprocess.check_output(["git", "-C", str(REPO), "show", sha+":"+p])) for sha,p in SOURCES]
out = GATE / "build/generated/pinned"
out.mkdir(parents=True, exist_ok=True)
for name, blob in blobs: (out/name).write_bytes(blob)
print("CELL-06.4: four exact pinned sources staged in isolated gate only")
