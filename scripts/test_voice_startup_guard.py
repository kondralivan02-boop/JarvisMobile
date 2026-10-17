#!/usr/bin/env python3
"""Host regression for the actual startup contract's AudioRecord check pattern."""
import re
from pathlib import Path

root = Path(__file__).resolve().parents[1]
validator = (root / "scripts/validate_voice_startup.py").read_text(encoding="utf-8")
source = (root / "app/src/main/java/io/jarvis/mobile/hearing/AndroidPcmSource.kt").read_text(encoding="utf-8")
start_method = source[source.index("override fun start()"):source.index("private fun probeClientSilencing()")]
marker = 'assert re.search(r"'
start = validator.find(marker)
assert start >= 0, "Expected guarded recorder-check regex missing"
pattern = validator[start + len(marker):].split('", record_start)', 1)[0]
regex = re.compile(pattern)

positives = [
    'check(record.recordingState==AudioRecord.RECORDSTATE_RECORDING)',
    'check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "not recording" }',
    'check(\n  record.recordingState \n == \n AudioRecord.RECORDSTATE_RECORDING\n)',
]
negatives = [
    'record.startRecording()',
    'if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) return',
    'check(record.recordingState != AudioRecord.RECORDSTATE_RECORDING)',
    'check(record.recordingState == AudioRecord.RECORDSTATE_STOPPED)',
    '// record.recordingState==AudioRecord.RECORDSTATE_RECORDING',
    '// check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING)',
]
for i, case in enumerate(positives):
    assert regex.search(case), f"Rejected valid guarded Kotlin comparison {i}"
for i, case in enumerate(negatives):
    assert not regex.search(case), f"Accepted invalid/non-guarding case {i}"
assert regex.search(start_method), "Actual Android PCM start() lacks guarded RECORDING assertion"
print(f"VOICE STARTUP RECORDER GUARD: PASS; cases={len(positives) + len(negatives) + 1}")
