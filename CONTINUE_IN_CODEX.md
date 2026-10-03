# Continue JarvisMobile in Codex / ChatGPT Work

Paste or use this as the first instruction:

> Continue development of `kondralivan02-boop/JarvisMobile` from branch `stabilize/first-apk`. Read `CODEX_HANDOFF.md`, `PROJECT_STATE.json`, `FIRST_APK.md`, and `DEVELOPMENT_RULES.md` before changing code. The current milestone is FIRST INSTALLABLE APK. Do not add product features. First obtain a real `:bootstrap:assembleDebug`, install/launch it on the target Samsung Galaxy A52 SM-A525F, then compile `:app:assembleDebug` and fix only real compiler/runtime errors. Treat repository code as source of truth. Use atomic commits and verify every claimed change.

Useful first commands inside a working Android environment:

```bash
git switch stabilize/first-apk
bash scripts/build_bootstrap_local.sh
```

If bootstrap succeeds:

```bash
./gradlew --no-daemon --stacktrace :app:assembleDebug
```

Expected bootstrap artifact:

```text
bootstrap/build/outputs/apk/debug/bootstrap-debug.apk
```

Expected full debug artifact:

```text
app/build/outputs/apk/debug/app-debug.apk
```
