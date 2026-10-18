# Agent start — Jarvis Lab (active product)

**Owner decision: 2026-10-18.** This is the historical `JarvisMobile` GitHub repository,
but the only active development product is **Jarvis Lab** (`io.jarvis.mobile.lab`).
Old Jarvis Mobile (`io.jarvis.mobile`) is **LEGACY / FROZEN**, not deleted.
This is a documented product policy, not a branch-protection setting or proof of an APK.

## Before working

1. Read [AGENTS.md](AGENTS.md), [DEVELOPMENT_RULES.md](DEVELOPMENT_RULES.md),
   [docs/JARVIS_LAB_PRODUCT_DIRECTION.md](docs/JARVIS_LAB_PRODUCT_DIRECTION.md)
   and current handoffs; inspect the selected Lab branch and commit SHA.
2. Inspect recent commits, parallel Grok/Cursor/other-agent branches and applicable
   source files. Check the local dirty worktree if your execution environment provides one.
3. Never assume that `main` is the up-to-date Lab code, or that all experimental
   branches have been integrated. Choose the exact task branch before changing files.
4. Prefer existing `AgentRuntime`, `ActionEngine`, OwnerGate, Cognitive Core,
   LocalBrain, TaskContext and CELL contracts to duplicate subsystems.
5. Lab builds target `bash scripts/build_lab.sh` / `:app:assembleLab`, never
   `:app:assembleDebug` as a substitute. Require signed APK evidence and
   compatible installed Lab identity before any upgrade claim.
6. No changes to stable Mobile, `main`, signing, production, GitHub Actions or
   unrelated branches without explicit authorization. No merging, forced push,
   deletion of shared code, or repo rename as part of a routine task.
7. Distinguish INSPECTED, COMMITTED, JVM TESTED, ANDROID BUILT and DEVICE VERIFIED.
   A commit, JVM test or documentation change is not an Android/device result.

## Archived context

Historical `README.md` and older runtime handoffs document the original Mobile
prototype and selected previous test snapshots. They do not override the active Lab
product decision. Jarvis Lab retains a separate install and owner identity.
This start file intentionally makes **no claim** that all experimental changes
or the latest Grok commits are present in one built APK.
