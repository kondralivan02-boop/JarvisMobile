# JarvisLab microphone icon and outside-app activity outline

Source branch: `feature/lab-mic-icon-action-overlay-20261018`.

- Voice row has a 44 dp monochrome microphone icon beside Stop. The icon is crossed out when the persisted Lab microphone veto is enabled.
- Mute changes microphone capture only. It never calls the Jarvis STOP path, cancels an Android task, or disables OwnerGate. Text UI and already-authorized tasks remain active.
- The existing AccessibilityService owns an optional, passive `TYPE_ACCESSIBILITY_OVERLAY` with a thin border and a small top-right status label. Planning and action-dispatch are different labels; no success is inferred from dispatch.
- The frame appears only outside Jarvis when the display is interactive, Android is unlocked, Accessibility is actually connected, and the assistant is planning/dispatching an action. Short dispatches retain a 1.5 s evidence-only visibility window. The overlay never intercepts touches, takes screenshots, reads secret field content for display, or issues device actions.
- Android may suppress Accessibility overlays, and the frame is unavailable if Accessibility is disabled, the foreground package is unknown, or the process is gone. It is a supplemental signal, **not** a guaranteed security enforcement mechanism or proof of task success.
- The existing click/swipe coordinate markers remain independent.
- No `SYSTEM_ALERT_WINDOW`, extra service, Android secure-settings write, screen-capture permission, or main/prod changes.
- Verification: `python3 scripts/test_lab_privacy_accessibility.py`; `python3 scripts/test_lab_outside_action_overlay.py`; `bash scripts/build_lab.sh`; `./gradlew :app:lintLab` when Android SDK and protected Lab build/signing inputs are available.
- Device gate (not established by host tests): with OwnerGate AUTHORIZED and Accessibility connected, open another ordinary app; trigger a benign Jarvis action; visually confirm the border/label appears and hides after completion or Stop. Test screen-off and keyguard hiding, manual touches passing through the frame, process death, and microphone mute preserving text commands. Never use password, payment, or banking screens for initial tests.
