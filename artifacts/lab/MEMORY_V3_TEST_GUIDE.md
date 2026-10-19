# Jarvis Lab — Cognitive Memory Validation V3 (Samsung Galaxy A52)

**Branch:** `experiment/lab-cognitive-memory-v3-20261019`  
**APK:** `/opt/cursor/artifacts/JarvisLab-Cognitive-Memory-V3.apk`  
**package / applicationId:** `io.jarvis.mobile.diagnostics.lab`  
**versionCode:** 9 (side-by-side with Lab `io.jarvis.mobile.lab` versionCode 7)  
**Signing:** Android Debug (same cert fingerprint prefix `4709a531…` as stress8 / Standalone)  
**DEVICE VERIFIED:** NO (this guide is install + operator steps only; no adb from the agent)

## 1. Install (owner device)

Install next to Lab — do **not** uninstall `io.jarvis.mobile.lab`.

```bash
adb install -r /path/to/JarvisLab-Cognitive-Memory-V3.apk
adb shell am start -n io.jarvis.mobile.diagnostics.lab/.lab.LabCognitiveDiagnosticActivity
```

Or open the launcher entry for the diagnostics Lab package.

## 2. What to tap

1. **«Скопировать полный отчёт»** — always enabled; copies the full text report (scenarios/stats + Memory V3 or legacy stress).
2. **«ПАМЯТЬ V3»** — primary V3 run (BENCHMARK → MEMORY_STRESS 5000 → SAFETY×50). Runs on a worker thread; UI stays responsive.
3. **«ОСТАНОВИТЬ»** — cooperative stop for Memory V3 or legacy stress.
4. **«СТРЕСС-ТЕСТ»** — legacy stress8 path (still available).
5. Typed scenario buttons / «Запустить все сценарии» — optional; not required for V3.

Only one of Memory V3 / stress can run at a time.

## 3. What Memory V3 measures

| Stage | Behavior |
| --- | --- |
| **BENCHMARK** | Warmup then timed cognitive cycles; reports µs p50/p95/max + sample size. **No forced GC** inside the series. |
| **MEMORY_STRESS** | 5000 sequential unique `taskId`s; **no** `IsolatedCognitiveCycle` reset between tasks. Checkpoints at 0,64,256,500,1000,2000,3000,4000,5000. Heap before/after **requested** GC only at checkpoints (outside timed ops). PSS + native heap recorded. Stabilization: STABILIZED / GROWING / INCONCLUSIVE. |
| **SAFETY×50** | Ownership, STOP, cancel, rebind, stale token, duplicate — 50 rounds with varying ids/generations. **Deterministic single-thread state-change simulation**, not a multithreaded race harness. `dispatch` must stay 0. |

### PSS source (fix vs stress8)

- Own process: `Debug.getPss()` (primary) or `Debug.getMemoryInfo().totalPss` (fallback).
- Values are **kB × 1024 → bytes**.
- Report names `heapSource` / `pssSource` / `nativeHeapSource`.
- **Does not** overwrite with `ActivityManager.getProcessMemoryInfo` (that path returned identical PSS start/end on SM-A525F stress8).
- Memory samples are taken at checkpoints / start / end — **not** every iteration.

### Replay-protection boundary

`IsolatedCognitiveCycle.MAX_SEEN_SCOPES = 64` (LRU). Duplicate rejection holds **only while the scope remains in the LRU**. After eviction, replaying the same `eventId` in that scope is **not** guaranteed `DUPLICATE` until process death. The JVM probe `replay after MAX_SEEN_SCOPES eviction is NOT duplicate (LRU boundary)` documents this. Do not claim process-lifetime rejection for every historical scope.

## 4. How to read the verdict

- **PASS** — stages completed with no dispatch, memory stabilized (or N/A), safety OK.
- **FAIL** — cycle failure, `dispatch≠0`, heap marked GROWING after checkpoints, or safety failure.
- **INCONCLUSIVE** — ambiguous heap/PSS trend (e.g. GC not guaranteed / noisy). **Never treat as PASS.**
- **ABORTED** — STOP or overall time limit / memory abort threshold.
- **SKIPPED** — stage not run because a prior stage blocked it.

Report also separates **wallMs** (total wall clock) from **cognitiveUs** (timed cognitive compute).

If the UI **Scenarios** list is empty while `stats runs=… hist=…` is non-zero: stats may still include **internal SAFETY / diagnostic** scenarios. The copied report explains this.

## 5. Time / safety expectations

- Overall limit is raised for 5000 + checkpoints but stays bounded (~7 minutes class).
- GC is **never** requested on the UI thread.
- `Runtime.gc()` is a hint only — `heapAfterGc` may not reflect a completed collection.
- Live Android actions stay OFF; no new permissions.

## 6. What to send back

1. Full copied report from **«Скопировать полный отчёт»** (or screen text).
2. Package identity: `adb shell dumpsys package io.jarvis.mobile.diagnostics.lab | grep -E 'versionName|versionCode|signatures'`.
3. Optional: meminfo before/after if investigating PSS further.

## 7. What this run does NOT prove

- Device-verified result from the cloud agent (DEVICE VERIFIED = NO).
- Real multithreaded races (SAFETY×50 is single-thread simulation).
- Process-lifetime replay rejection after LRU eviction.
- That `Runtime.gc()` actually collected.
- Production Runtime / CELL / OwnerGate / ActionEngine / NeuroVoice behavior.
