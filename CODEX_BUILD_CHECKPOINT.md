# Codex build checkpoint

Status: READY_FOR_EXECUTABLE_VERIFICATION

Branch: `feature/runtime-self-test`

Prepared code ancestor: `5ca268aec38ac7947a9b48a1b8d583d3f872f1ce`

The branch tip also contains documentation-only handoff/state updates after that code ancestor. Build the latest branch tip after `git pull --ff-only`.

## Required first pass

```bash
git switch feature/runtime-self-test
git pull --ff-only
git diff --check
bash scripts/build_runtime_self_test.sh
```

Do not skip validators or JVM refresh tests.

If anything fails, fix only the first concrete validator/compiler/Gradle error, rerun the same entry point, and continue until either BUILD SUCCESSFUL or one evidenced blocker remains.

## Required report

```text
HEAD: <exact sha>
VALIDATORS: <actual results>
JVM REFRESH TESTS: <actual result>
GRADLE: BUILD SUCCESSFUL | FAILED
APK: <actual path or NONE>
APK SIZE: <bytes or NONE>
SHA256: <hash or NONE>
APKSIGNER: <actual result or NOT RUN>
FIRST FAILURE: <exact concise error if failed>
```

Do not claim TESTED, BUILT, or DEVICE_VERIFIED without the corresponding evidence.
