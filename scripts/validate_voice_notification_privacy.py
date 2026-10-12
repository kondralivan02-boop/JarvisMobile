#!/usr/bin/env python3
"""Fail closed if voice foreground notifications expose recognized commands or TTS.

Checks only notification wiring, not Android's final lock-screen presentation.
"""
from pathlib import Path

source = (
    Path(__file__).resolve().parent.parent
    / "app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt"
).read_text(encoding="utf-8")

execute = source.split("private fun executeCommand(command: String)", 1)[1].split(
    "private fun loadModelIfPossible()", 1
)[0]
speak = source.split("private fun speak(text: String)", 1)[1].split(
    "private fun startAsForeground(", 1
)[0]

assert 'updateNotification("Выполняю команду…")' in execute
assert 'updateNotification("Озвучиваю ответ…")' in speak
assert 'setContentText(status)' in source
assert source.count('updateNotification("Выполняю команду…")') == 1
assert source.count('updateNotification("Озвучиваю ответ…")') == 1
assert 'updateNotification("Выполняю: " + command' not in source
assert 'updateNotification(clean.take(' not in source
assert "updateNotification(command" not in source
assert "updateNotification(text" not in source
assert "updateNotification(raw" not in source
print("VOICE NOTIFICATION PRIVACY: PASS 10 checks")
