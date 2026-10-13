#!/usr/bin/env bash
set -euo pipefail
gate="$(cd "$(dirname "$0")/.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
python3 "$gate/prepare_sources.py"
kotlinc "$gate/build/generated/pinned/ExperienceJournal.kt" \
    "$gate/src/main/java/io/jarvis/cell/adaptergate/InterruptedWriteProbe.kt" \
    "$gate/tests/ProcessWriteProbeHost.kt" -include-runtime -d "$tmp/probe.jar"
python3 - "$tmp/probe.jar" "$tmp" <<'PY'
import pathlib, subprocess, sys, time
jar, folder = sys.argv[1:]
marker = pathlib.Path(folder) / 'history.cel.pause'
child = subprocess.Popen(['java', '-cp', jar, 'io.jarvis.cell.adaptergate.ProcessWriteProbeHost', 'child', folder])
try:
    deadline = time.monotonic() + 15
    while not marker.is_file() or marker.read_bytes() != b'flushed-before-rename':
        assert child.poll() is None, 'child exited before actual test write pause'
        assert time.monotonic() < deadline, 'write pause timeout'
        time.sleep(0.01)
    child.kill()  # Only the child process created above, never another app/process.
    assert child.wait(timeout=5) == -9, 'expected actual SIGKILL'
    subprocess.run(['java', '-cp', jar, 'io.jarvis.cell.adaptergate.ProcessWriteProbeHost', 'verify', folder], check=True)
finally:
    if child.poll() is None:
        child.kill(); child.wait(timeout=5)
PY
