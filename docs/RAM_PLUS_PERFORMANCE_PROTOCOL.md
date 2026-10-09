# Jarvis Lab: RAM Plus +4 GB performance baseline (stage 3)

Target: Samsung Galaxy A52 (SM-A525F), Android 14 / One UI 6.1. Owner reports **4 GB physical RAM + 4 GB Samsung RAM Plus** enabled in system settings. This is a **user-confirmed setting**, not an Android API measurement.

## Measurement semantics

Passive Self-Test now includes:
- `Runtime load`: process PSS in MB (proportional resident memory), Java heap-used MB, Android system available/total MB, available fraction, OS low-memory threshold, OS `lowMemory` flag, agent busy state.
- `Voice telemetry`: accumulated successful STT callbacks, STT errors, and `ERROR_NO_MATCH(7)`.
- `Voice task latency`: p50/p90 milliseconds and sample counts for most recent in-process **completed** voice tasks with `LOCAL` or `CLOUD` route. Counts capped by `TaskEvidenceLedger`'s 32 snapshots; may be zero after process restart.
- `Task evidence`: verified vs unverified/blocked/cancelled states. Manual-confirmation tasks are explicitly omitted from latency percentiles because the user's wait time dominates them.

Latency timer begins as soon as `VoiceForegroundService.executeCommand` starts and ends on ledger transition to a terminal result. It **includes** authorization and command execution but **does not** include STT/wake-word detection before `executeCommand`, nor final spoken TTS playback. Cloud tasks may be answers without Android actions; their route result remains unverified. `p50/p90` summarize short bounded samples, not a statistically robust performance claim.

**Do not interpret `system_total_mb` or Linux swap as RAM Plus capacity.** Samsung RAM Plus is a settings feature involving virtual memory; Android's public memory stats do not reliably expose an authoritative `RAM Plus = 4 GB` readout. The reported PSS and available memory also cannot show by themselves whether RAM Plus improves real responsiveness.

No background polling, new foreground service, wake locks, permission changes, logs of command contents, or persistent telemetry introduced. Self-Test samples on demand, as before.

## A52 device test (first RAM Plus ON baseline)

1. Build the new isolated Lab APK using the repository's normal signed-build workflow; verify it installs as Lab, **not** over the stable app. Confirm build hash and signature before installation.
2. Reboot if the device's RAM Plus setting requires it; leave the phone in its normal network/VPN state. Note the setting `RAM Plus +4 GB`.
3. Start Jarvis Lab, leave voice mode OFF for two minutes, take Self-Test. Capture `Runtime load`; expect no completed command samples.
4. Enable voice, speak the same benign tasks 10 times in a comparable quiet setting (e.g. `Джарвис, домой` and `Джарвис, выключи фонарик`). Stop and review Self-Test. Record `local_n`, p50/p90, STT success/error count delta, process PSS and heap.
5. Test a few cloud queries under the same stable network, and record `cloud_n` separately. **Do not** compare cloud and local times as though network/model time were equal.
6. Leave the phone locked for 10 minutes with the app voice mode enabled only if this is its normal intended configuration. Unlock, repeat a simple wake-phrase command, and check whether the service is still running. Record errors, responsiveness, Android battery optimizations, OS low-memory signal.
7. Repeat steps 3–6 at least 3 times. Compare similar conditions and avoid opening memory-intensive unrelated apps during a test. In particular, process PSS at an idle point and after speech are **different contexts**.

## Optional RAM Plus OFF comparison

Only if the owner wants to perform the comparison: disable RAM Plus in Samsung settings (restart if required), run the **same signed Lab build**, same workload/network/screen states, then restore +4 GB if preferred. This is not required to begin tests. Without this A/B pair, do not claim RAM Plus either improved or degraded Jarvis.

## Build and verification

```sh
git switch feature/runtime-performance-sampling-20261009
bash scripts/test_voice_task_trace.sh
bash scripts/test_task_evidence_ledger.sh
bash scripts/build_performance_lab.sh
```

The `build_performance_lab.sh` command requires owner-bound `JARVIS_LAB_OWNER_DEVICE_SHA256` and `JARVIS_LAB_OWNER_ACCOUNT_SHA256` environment variables held privately in the build environment, JDK 17 and Android SDK 37. It only assembles `:app:assembleLab`, refuses packages other than `io.jarvis.mobile.lab`, checks the APK signature, prints SHA-256, and never installs automatically. Do not run `build_runtime_self_test.sh` to make Lab: that script assembles `:app:assembleDebug`, package `io.jarvis.mobile`, which is the stable-app package. A differently signed Lab APK cannot update a previously installed Lab APK without matching the original signing certificate.

Run and capture real test/build output and signature before upgrading the on-device Lab APK. This branch is **SOURCE-ONLY** until that independent evidence exists.
