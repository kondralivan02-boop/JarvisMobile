# Development rules — JarvisMobile

## Foundational Jarvis Lab identity — mandatory for every agent and environment

Read [Jarvis Lab foundational neural-link architecture](docs/architecture/JARVIS_LAB_FOUNDATIONAL_NEURAL_LINK_PRINCIPLES.md) **before** writing code, launching tasks or proposing architectural changes. Jarvis is ONE agent with specialized areas and addressable feedback-linked connections. Cognitive Core is a functional coordination/reasoning area, not a second full AI; own weights are integrated into the same organism. Do not add components or phrase templates without evidence and A52 cost measurement. This includes Work and Codex agents. **Never auto-launch Work/Codex without explicit owner approval; never run GitHub Actions.**

These are project rules, not optional style suggestions.

## Execution

- Never say work was done unless a real tool/code action occurred.
- Never simulate background work.
- On `го` / continue: act immediately when tools are available.
- Report errors with cause and actual fix.
- Prefer verification over confident guessing.
- Separate repository/static evidence from build/runtime/device evidence.

## Git

- Current runtime stabilization branch: `feature/runtime-self-test`.
- Keep `main` and `stabilize/first-apk` intact unless the user explicitly changes the integration plan.
- Use fast-forward-safe work; no force-push/rebase of shared project history.
- Prefer small, coherent commits and validate the resulting HEAD.

## Current stabilization scope

The first APK milestone has passed. Current work is runtime stabilization on a real Android device.

Priorities:

1. regressions/crashes/ANRs and phone-wide lag attributable to Jarvis;
2. truthful action completion (never claim an Android action succeeded merely because an event was dispatched);
3. deterministic action execution and media/session correctness;
4. auth/session refresh reliability;
5. voice stability and resource usage;
6. safe notification/SMS/call/calendar flows;
7. Screen Vision and multi-step agent reliability;
8. local fast-path/latency telemetry;
9. network/VPN diagnostics;
10. release hardening/signing.

Avoid unrelated feature expansion while a known runtime regression is open.

## Truth hierarchy

1. Real compiler/runtime/device result.
2. Current repository code.
3. Contract/validator/JVM test result.
4. Documentation.
5. Assumptions.

Static PASS is never equivalent to successful Android compilation or a successful device action.
A dispatched Android/media event is not proof that target state changed.

## Real-device preflight

- Before every Samsung Galaxy A52 runtime/regression test, explicitly remind the user to enable `JarvisAccessibilityService`.
- Treat Accessibility as a mandatory preflight for any test whose truthfulness depends on observed screen/package state.
- If Self-Test reports `NOT_CONFIGURED`, do not interpret Home/Recents, Camera, notification-open, semantic click, or other Accessibility-dependent results until the service is re-enabled.
- Repeat this reminder after every APK update/reinstall because Android/Samsung may leave the sideloaded app's Accessibility service disabled.

## Build and verification

For a prepared Linux/Codex environment:

```bash
bash .devcontainer/setup-android.sh
bash scripts/build_runtime_self_test.sh
```

Before declaring a change ready for device testing, require the strongest available evidence from the environment: validators/tests, Gradle compile/build, and `git diff --check`. If Android SDK/Gradle execution is unavailable, state that limitation explicitly.

## Safety

- Keep password fields redacted and non-typable automatically.
- Keep high-impact actions confirmation-gated locally.
- Enrollment mode may test assistant communication but must not execute Android actions.
- Never reuse the previously exposed signing key.
- Never commit signing secrets/tokens/passwords/API keys or owner-binding secrets.
- Preserve OwnerGate authorization checks around Android actions.

## External APIs

OpenAI and Android product/API behavior can change.

Before changing auth/scopes/endpoints or relying on new Android restrictions:

- check current official documentation;
- record the source/decision in repo docs when material.

## Versioned artifact storage and additive mirrors

- Follow [the JarvisLab artifact storage policy](docs/ARTIFACT_STORAGE_POLICY.md) when publishing source archives, APK files, reports or new storage mirrors.
- New storage targets add copies; they never replace existing mandatory destinations or change old URLs. Keep each APK version independently, verify per-destination SHA-256 and publish an honest PARTIAL status if any destination failed.
- Never overwrite/delete old artifacts, weaken OwnerGate, run GitHub Actions or touch `main` just to publish a binary. A text-only GitHub manifest does not count as a GitHub APK upload.
