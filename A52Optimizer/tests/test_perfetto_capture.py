#!/usr/bin/env python3
"""Offline tests for Perfetto capture. No Android device required."""
from pathlib import Path
import importlib.util
import sys
import subprocess
import tempfile
import unittest
from unittest.mock import patch

SOURCE = Path(__file__).resolve().parents[1] / "tools" / "perfetto_capture.py"
spec = importlib.util.spec_from_file_location("perfetto_capture", SOURCE)
mod = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = mod
spec.loader.exec_module(mod)

class ConfigTests(unittest.TestCase):
    def test_config_contains_frametimeline_and_sched(self):
        config = mod.make_config(12)
        self.assertIn('name: "android.surfaceflinger.frametimeline"', config)
        self.assertIn('ftrace_events: "sched/sched_switch"', config)
        self.assertIn('atrace_apps: "com.openai.chatgpt"', config)
        self.assertIn("duration_ms: 12000", config)
        self.assertEqual(config.count("{"), config.count("}"))

    def test_config_rejects_invalid_duration(self):
        for n in (0, 2, 31, 999):
            with self.assertRaises(ValueError):
                mod.make_config(n)

    def test_config_rejects_injected_package(self):
        with self.assertRaises(ValueError):
            mod.make_config(10, 'com.openai.chatgpt"; rm -rf /; "')

    def test_devices_single_authorized(self):
        with patch.object(mod, "adb_call", return_value="List of devices attached\nserial1\tdevice\n"):
            self.assertEqual(mod.select_device("adb", None), "serial1")

    def test_devices_reject_unauthorized(self):
        with patch.object(mod, "adb_call", return_value="List of devices attached\nserial1\tunauthorized\n"):
            with self.assertRaises(RuntimeError):
                mod.select_device("adb", None)

    def test_devices_reject_ambiguous(self):
        with patch.object(mod, "adb_call", return_value="List of devices attached\nA\tdevice\nB\tdevice\n"):
            with self.assertRaisesRegex(RuntimeError, "--serial"):
                mod.select_device("adb", None)

    def test_devices_explicit_serial(self):
        with patch.object(mod, "adb_call", return_value="List of devices attached\nA\tdevice\nB\tdevice\n"):
            self.assertEqual(mod.select_device("adb", "B"), "B")

    def test_adb_command_does_not_use_shell(self):
        with patch.object(mod.subprocess, "run", return_value=subprocess.CompletedProcess(["adb"], 0, "OK", "")) as run:
            self.assertEqual(mod.adb_call("adb", "dev", ["shell", "getprop", "ro.product.model"]), "OK")
            self.assertEqual(run.call_args.args[0][:3], ["adb", "-s", "dev"])
            self.assertNotIn("shell", run.call_args.kwargs)

    def test_adb_failure_is_not_silent(self):
        with patch.object(mod.subprocess, "run", return_value=subprocess.CompletedProcess(
                ["adb"], 1, "", "offline")):
            with self.assertRaisesRegex(RuntimeError, "offline"):
                mod.adb_call("adb", None, ["devices"])

    def test_capture_stores_trace_and_metadata(self):
        def fake_adb(adb, serial, command, *, input_text=None, timeout=25):
            if command[0] == "devices":
                return "List of devices attached\nA\tdevice\n"
            if command[:3] == ["shell", "pm", "path"]:
                return "package:/data/app/chatgpt/base.apk\n"
            if command[:3] == ["shell", "getprop", "ro.product.model"]:
                return "SM-A525F\n"
            if command[:3] == ["shell", "getprop", "ro.build.version.release"]:
                return "14\n"
            if command[0] == "pull":
                Path(command[-1]).write_bytes(b"x" * 1024)
            if command[:2] == ["shell", "perfetto"]:
                self.assertIn('android.surfaceflinger.frametimeline', input_text)
            return ""
        with tempfile.TemporaryDirectory() as tmp:
            with patch.object(mod, "adb_call", side_effect=fake_adb):
                trace, info = mod.capture("adb", None, "reply", 5, Path(tmp), prompt=False)
            self.assertEqual(trace.stat().st_size, 1024)
            self.assertIn('"android": "14"', info.read_text(encoding="utf-8"))
            self.assertIn("NOT_ANALYZED", info.read_text(encoding="utf-8"))
            self.assertFalse(trace.with_name(trace.name + ".partial").exists())

    def test_capture_does_not_claim_success_when_pull_fails(self):
        def fake_adb(adb, serial, command, *, input_text=None, timeout=25):
            if command[0] == "devices":
                return "List of devices attached\nA\tdevice\n"
            if command[:3] == ["shell", "pm", "path"]:
                return "package:/data/app/chatgpt/base.apk\n"
            if command[:2] == ["shell", "getprop"]:
                return "14\n"
            if command[0] == "pull":
                raise RuntimeError("ADB: pull failed")
            return ""
        with tempfile.TemporaryDirectory() as tmp:
            with patch.object(mod, "adb_call", side_effect=fake_adb):
                with self.assertRaisesRegex(RuntimeError, "pull failed"):
                    mod.capture("adb", None, "reply", 5, Path(tmp), prompt=False)
            self.assertEqual(list(Path(tmp).glob("*.perfetto-trace")), [])

if __name__ == "__main__":
    unittest.main()
