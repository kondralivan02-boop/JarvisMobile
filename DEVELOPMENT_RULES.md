# Development rules — JarvisMobile

These are project rules, not optional style suggestions.

## Execution

- Never say work was done unless a real tool/code action occurred.
- Never simulate background work.
- On `го` / continue: act immediately when tools are available.
- Report errors with cause and actual fix.
- Prefer verification over confident guessing.

## Git

- Working stabilization branch: `stabilize/first-apk`.
- Keep `main` intact until stabilization milestone is complete.
- Prefer atomic multi-file commits using one tree/commit.
- Do not scatter partially-related edits across many unrelated commits when one atomic change is safer.

## Current freeze

Until first APK is installed and launched:

- no new actions;
- no new UI features;
- no new wake-word engine;
- no commercialization work;
- no architecture rewrites unless required by actual compiler/runtime evidence.

Allowed work:

- build fixes;
- compiler fixes;
- crash fixes;
- manifest/resource fixes;
- smoke-test fixes;
- CI/devcontainer fixes;
- security/test corrections;
- documentation.

## Truth hierarchy

1. Real compiler/runtime/device result.
2. Current repository code.
3. Contract tests.
4. Documentation.
5. Assumptions.

Static PASS is never equivalent to successful Android compilation.

## Safety

- Keep password fields redacted and non-typable automatically.
- Keep high-impact actions confirmation-gated locally.
- Enrollment mode may test assistant communication but must not execute Android actions.
- Never reuse the previously exposed signing key.
- Never commit signing secrets/tokens/passwords/API keys.

## External APIs

OpenAI and Android product/API behavior can change.

Before changing auth/scopes/endpoints or relying on new Android restrictions:

- check current official documentation;
- record the source/decision in repo docs when material.

