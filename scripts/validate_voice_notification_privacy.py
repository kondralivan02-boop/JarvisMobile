#!/usr/bin/env python3
"""Source-level privacy guard for the Android foreground voice notification.

No Android runtime or permissions are needed. This specifically prevents
accidentally showing raw user commands and TTS replies on a lock screen.
"""
from pathlib import Path

source = (Path(__file__).resolve().parent.parent /
          "app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt").read_text(encoding="utf-8")
assert source.count('updateNotification("Выполняю команду…")') == 1
assert source.count('updateNotification("Озвучиваю ответ…")') == 1

execute = source.split("private fun executeCommand(command: String)", 1)[1].split(
    "private fun loadModelIfPossible()", 1
)[0]
speak = source.split("private fun speak(text: String)", 1)[1].split(
    "private fun startAsForeground(", 1
)[0]
assert 'updateNotification("Выполняю команду…")' in execute
assert 'updateNotification("Озвучиваю ответ…")' in speak
assert 'updateNotification("Выполняю: " + command.take(60))' not in source
assert "updateNotification(clean.take(" not in source
assert "updateNotification(command" not in source
assert "updateNotification(text" not in source
assert 'setContentText(status)' in source
print("VOICE NOTIFICATION PRIVACY: PASS")
