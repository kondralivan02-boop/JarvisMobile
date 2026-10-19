# Jarvis Lab — Э1 Cognitive Core Hardening (operator guide)

**Branch:** `experiment/lab-cognitive-e1-hardening-20261019`  
**APK:** `/opt/cursor/artifacts/JarvisLab-Cognitive-E1.apk`  
**package:** `io.jarvis.mobile.diagnostics.lab`  
**versionCode:** 10  
**Signing:** Android Debug (`4709a531…`)  
**DEVICE VERIFIED:** NO (no adb from agent)

## Install

Side-by-side with Lab (`io.jarvis.mobile.lab` versionCode 7). Do not uninstall Lab.

```bash
adb install -r /path/to/JarvisLab-Cognitive-E1.apk
adb shell am start -n io.jarvis.mobile.diagnostics.lab/.lab.LabCognitiveDiagnosticActivity
```

## What to tap

1. **Скопировать полный отчёт** — always on  
2. **ПАМЯТЬ V3** — BENCHMARK + MEMORY_STRESS(5000) + SAFETY×50 + post-SAFETY checkpoint  
3. **СТРЕСС-ТЕСТ** — legacy path (mutually exclusive with V3)  
4. **ОСТАНОВИТЬ** — cooperative stop  

Only one of Stress / Memory V3 can run (atomic run lock).

## E1 hardening notes for reading the report

- **Heap** may be sampled every iteration; **PSS/native** only at checkpoints / watchdog / start-end / post-SAFETY.  
- **SAFETY** duration is real wall time (not `computeUs=0`).  
- **INCONCLUSIVE** ≠ PASS.  
- **LRU** (`MAX_SEEN_SCOPES=64`) is bounded history, not a security boundary; ownership/generation gate live acceptance.  
- **SAFETY×50** = deterministic single-thread simulation; parallel exclusion is a separate multithreaded lock test (JVM).  
- `buildRef` must equal the commit SHA of the clean tree used to build the APK.

## What this does NOT prove

- A52 device run (DEVICE VERIFIED = NO)  
- Production AgentRuntime wiring (Э2)  
- Android authorization (OwnerGate / AndroidOperationAuthority untouched)
