#!/usr/bin/env python3
"""Offline unit tests; no ADB, phone or SDK."""
import importlib.util
from pathlib import Path
import sys
import unittest

SOURCE = Path(__file__).resolve().parents[1] / "tools" / "frame_probe.py"
spec = importlib.util.spec_from_file_location("frame_probe", SOURCE)
module = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = module
spec.loader.exec_module(module)

HEADER = "Flags,IntendedVsync,FrameCompleted"
def dataset(*rows):
    return "junk before\n---PROFILEDATA---\n" + HEADER + "\n" + "\n".join(rows) + "\n---PROFILEDATA---\n"

class FrameProbeTests(unittest.TestCase):
    def test_parses_realistic_block(self):
        raw = dataset("0,1000000000,1010000000", "0,1020000000,1060000000")
        result = module.analyze_text(raw, 60)
        self.assertEqual(result["frames"], 2)
        self.assertEqual(result["slow_pipeline_frames"], 1)
        self.assertEqual(result["over_2_budgets"], 1)
        self.assertEqual(result["p95_ms"], 40.0)

    def test_excludes_flagged_invalid_duplicate(self):
        raw = dataset("1,1000000000,1020000000", "0,0,1", "0,5,4",
                      "0,1000000000,1010000000", "0,1000000000,1010000000", "broken")
        result = module.analyze_text(raw, 90)
        self.assertEqual(result["frames"], 1)
        self.assertEqual(result["skipped_rows"],
                         {"invalid": 3, "flagged": 1, "duplicates": 1, "blocks": 1})

    def test_90hz_detects_12ms_frame(self):
        raw = dataset("0,1000000000,1012000000")
        self.assertEqual(module.analyze_text(raw, 60)["slow_pipeline_frames"], 0)
        self.assertEqual(module.analyze_text(raw, 90)["slow_pipeline_frames"], 1)

    def test_header_order_changes(self):
        raw = "---PROFILEDATA---\nFrameCompleted,Flags,IntendedVsync,Extra\n1100000000,0,1000000000,2\n---PROFILEDATA---"
        self.assertEqual(module.analyze_text(raw, 60)["max_ms"], 100)

    def test_rejects_no_data_and_bad_header(self):
        with self.assertRaisesRegex(ValueError, "Нет пригодных"):
            module.analyze_text("hello", 60)
        with self.assertRaisesRegex(ValueError, "Неизвестный формат"):
            module.analyze_text("---PROFILEDATA---\nFlags\n0\n---PROFILEDATA---", 60)

    def test_rejects_incorrect_hz(self):
        with self.assertRaises(ValueError):
            module.analyze_text(dataset("0,1000000000,1020000000"), 0)

    def test_frozen_and_nearest_rank(self):
        raw = dataset("0,1000000000,2000000000", "0,2100000000,2110000000")
        result = module.analyze_text(raw, 60)
        self.assertEqual(result["over_700_ms"], 1)
        self.assertEqual(result["p50_ms"], 10)
        self.assertEqual(result["p99_ms"], 1000)

    def test_pending_timestamp_is_not_a_freeze(self):
        raw = dataset("0,1000000000,9223372036854775807", "0,1020000000,1032000000")
        for hz in (60, 90):
            result = module.analyze_text(raw, hz)
            self.assertEqual(result["frames"], 1)
            self.assertEqual(result["skipped_rows"]["invalid"], 1)
            self.assertEqual(result["max_ms"], 12)
            self.assertEqual(result["over_700_ms"], 0)

    def test_multiple_blocks(self):
        raw = dataset("0,1000000000,1010000000") + dataset("0,1030000000,1040000000")
        self.assertEqual(module.analyze_text(raw, 60)["frames"], 2)

if __name__ == "__main__":
    unittest.main()
