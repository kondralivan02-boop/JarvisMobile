# Local APK matrix (Codex, no CI)

Run with JDK17, SDK37/build-tools36, the pinned Gradle wrapper and standalone kotlinc:

```
bash scripts/build_all_local.sh
```

Outputs: `artifacts/all-local/summary.json`, per-target logs, verified top-level APKs. The runner fetches explicit refs and creates isolated local copies; it never pushes, installs, changes main or merges a PR. Combined means PR17's diff from merge-base applied on PR16 locally, with its source-diff SHA256 recorded. Its APK is not the output of a merged commit. It tests advisory V2 as-is; V2 is not integrated into Android dispatch.

Runtime requires `JARVIS_OWNER_DEVICE_SHA256` and `JARVIS_OWNER_ACCOUNT_SHA256`. Performance requires `JARVIS_LAB_OWNER_DEVICE_SHA256` and `JARVIS_LAB_OWNER_ACCOUNT_SHA256`. Supply via protected environment only. Missing/invalid values produce BLOCKED and nonzero overall status while independent variants continue. Lab enrollment is explicitly labelled. No binding values are printed by the runner.

Optional `JARVIS_LAB_PREVIOUS_APK` checks all Lab package IDs and signer certificates; target-specific `JARVIS_PREVIOUS_<VARIANT>_APK` overrides it. Missing prior artifact means update compatibility NOT_RUN, not PASS. v2 signer checks do not prove existing-device certificate compatibility if that device APK is unavailable.

`JARVIS_ALL_OUTPUT` chooses result directory. Isolated working copies remain available for review. Build entrypoints contain their own selected host suites. In addition the runner runs all combined Python validators and `scripts/test_local_stress.sh` once with compiled classes.

The fixed-seed JVM stress test has 10,000 randomized iterations and 170,000 assertions covering one-time tickets, wrong action, TTL boundary, cancellation epoch, observed camera/blank target gates, advisory trust policy, wake/stop matching and production OwnerGate. Android Context/BuildConfig/DeviceIdentity/OpenAiSession use JVM-only fixtures. Fixtures are not owner bindings and never enter APKs. The test does not emulate Keystore, Accessibility nodes/clicks, screen changes inside Android, STT/TTS callbacks, scheduler backoff or service lifecycle. Failure output includes seed and iteration; no forced gate release.

Real Samsung tests require re-enabling JarvisAccessibilityService after install and an authorized owner-bound build. No ADB/device session is implied by logical PASS. Script exit 1 with BLOCKED is intentional; there is no false aggregate SUCCESS.
