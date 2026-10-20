# Samsung Galaxy A52 — A2 Stabilization Lab test protocol

**Device:** Samsung Galaxy A52 (SM-A525F class), Android 14  
**APK under test:** **functional** Jarvis Lab — `io.jarvis.mobile.lab` from owner build on `D:\JarvisBuild` (`:app:assembleLab`), **not** the diagnostics-only package  
**versionCode expected:** 7  
**Branch under test:** `fix/lab-a2-stabilization-apk-20261020` (after owner verifies GitHub tip)  
**DEVICE VERIFIED by agent:** NO — this is an operator checklist only

Do **not** use `:app:assembleDiagnosticsLab` / `io.jarvis.mobile.diagnostics.lab` for this protocol. That APK covers Memory V3 / Cognitive Shadow diagnostic screens only and is not the real user voice route.

## 0. Pre-install identity

1. Confirm package id `io.jarvis.mobile.lab`, versionCode 7, BUILD_REF = branch HEAD.
2. Confirm signer matches the previously installed Lab if updating (`apksigner` / `verify_lab_update.sh`). A VM debug-signed APK will **not** update an owner-bound Lab.
3. Confirm OwnerGate mode:
   - Both `JARVIS_LAB_OWNER_*` baked → expect LOCKED path after OpenAI session.
   - Missing → ENROLLMENT_ONLY (Android actions intentionally blocked; voice/UI still usable for enrollment diagnostics).

## 1. Install / launch

```bash
adb devices
# Only if signature conflict with a differently signed Lab:
# adb uninstall io.jarvis.mobile.lab
adb install -r /path/to/owner-built-JarvisLab.apk
adb shell am start -n io.jarvis.mobile.lab/.MainActivity
```

Grant mic / notification / (if testing UI control) Accessibility **Jarvis Lab control** as needed. Do not run stable `io.jarvis.mobile` continuous voice at the same time (mic contention).

Optional diagnostic entry (not a substitute for voice checks):

```bash
adb shell am start -n io.jarvis.mobile.lab/.lab.LabCognitiveDiagnosticActivity
```

## 2. OwnerGate smoke

1. Open Lab → Runtime / diagnostics status: note ENROLLMENT_ONLY vs AUTHORIZED.
2. If owner-bound: confirm device/account match; a mismatch must refuse Android actions.
3. Enrollment-only builds must not execute Android actions even if the model proposes them.

## 3. Real voice route (what the code actually wires)

Implemented path (main + Lab hearing backend):

`mic → VoiceForegroundService / HearingEngine (LabHearingBackend) → recognition hypotheses → wake gate → (optional VoiceClarificationShadow) → AgentRuntime.matchLocal / orchestrator → OwnerGate-gated action or spoken answer → TTS / UI feedback`

Honest limits grounded in current code:

| Capability | Status |
|------------|--------|
| Wake name listen + STOP | Implemented in `VoiceForegroundService` |
| On-device Lab hearing backend | Lab-only factory; requires hearing models/AAR in Lab assets |
| Local command router / AgentRuntime | Implemented |
| Voice clarification shadow | Read-only Lab shadow on wake-accepted commands; not an execution engine |
| Cognitive Shadow observe-only | Lab cognitive path; `androidDispatchCount` must stay 0 from Shadow |
| CELL | OFF by default |
| Natural underspecified requests needing clarification | Shadow/clarification may classify; do not assume full hands-free resolution |
| Android volume / UI actions | Require OwnerGate AUTHORIZED + existing ActionEngine path — not Cognitive Shadow |

## 4. Voice scenarios (operator)

Run with screen on, Lab in foreground (or known hands-free opt-in if already enabled on this build — default OFF).

1. **Wake + simple reply:** wake name, then a harmless question; expect spoken/UI reply, no crash.
2. **Natural underspecified:** «Джарвис, мне сегодня музыку что-то плохо слышно» — expect clarification / local handling / safe refusal; must **not** dispatch Android from Cognitive Shadow; OwnerGate still gates any real volume action.
3. **STOP / interrupt:** start a longer turn; say «Стоп» mid-flight; listening/processing must cancel; no stuck wake loop.
4. **Re-arm:** after STOP, wake again and complete one short command.
5. **Lifecycle:** Home / recent-apps / screen off-on during listen; service should recover without permanent mic lock (note any failure exactly).
6. **Resources:** optional `adb shell dumpsys meminfo io.jarvis.mobile.lab` before/after a 2–3 minute listen session; look for obvious leaks only (not a formal PASS bar).

## 5. Cognitive diagnostic (optional, same Lab package)

If validating A2 ownership isolation on-device without the diagnostics APK:

1. Open **Jarvis Lab Cognitive Diagnostics**.
2. Run the Cognitive Shadow auto suite if exposed; expect PASS or attributed INCONCLUSIVE, never silent ownership FAIL.
3. Confirm live user task / cancellation epoch unchanged by diagnostic STOP alone.

Memory V3 / stress buttons on the **diagnostics.lab** package are out of scope for this functional Lab protocol.

## 6. What to send back

1. Package dumpsys snippet: versionName, versionCode, signatures.
2. OwnerGate mode observed.
3. Per-scenario notes (PASS / FAIL / INCONCLUSIVE) with exact utterance and result.
4. Any crash logcat around `VoiceForegroundService` / `HearingEngine` / `OwnerGate`.

## 7. What this protocol does NOT claim

- Agent DEVICE VERIFIED
- VM `assembleLab` APK is installable over owner-bound Lab
- Full natural-language music/volume control without OwnerGate
- Process-lifetime Cognitive Shadow guarantees beyond existing JVM contracts
