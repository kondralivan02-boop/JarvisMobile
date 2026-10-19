# Stage C hardening (Lab only)

**Date:** 2026-10-19. **Base:** `experiment/stage-c-owner-integration-20261019` @ `8cc60fed`. **Follow-up on:** `2453d674`.

## First hardening commit (`2453d674`)

1. `restart()` no longer rewinds `ownerGeneration`.
2. `proposeIfOwned` gained a live-state sampler overload.
3. `acceptIfOwned` existed but still returned the same token without content checks.

## Residual findings confirmed on `2453d674` (auditor probes)

| ID | Result | Fix |
|---|---|---|
| P2/H7 | CONFIRMED — frozen `LiveState` overload accepted STOP mid-propose | Removed public frozen overload |
| P3 | CONFIRMED — `Continuity.copy(meaningOrigin=USER_TURN)` laundered MODEL | `meaningOrigin` is `shadow.meaningOrigin` only; Continuity is not a data class |
| P4 | CONFIRMED — `Candidate.copy(capability=telephony…)` bound and planned | Candidate has no public copy; bind/propose require volume capability |
| P5 | CONFIRMED — `OwnedBinding.copy` forged proposal ids | Opaque `OwnedProposal`; ids only from binding via `revealIfOwned` |
| P6 | CONFIRMED — late `bindOwnership` with older requestGeneration evicted fresher owner | `STALE_BIND` when replacing a newer request for the same shadow task |
| H5 | CONFIRMED — `acceptIfOwned` ignored tampered plan content | Replaced by `revealIfOwned` with content/capability/worldEpoch checks |
| H6 | CONFIRMED — forged `Binding(identity.copy…)` with live generation passed | `Binding` private constructor; live owner compared by reference |
| P7 | CONFIRMED — aliased Continuity ids threw `IllegalArgumentException` | Pre-check + catch → `Rejected(ID_MISMATCH)` |
| H1–H4, H8, P1, P1b | NOT REPRODUCED on `2453d674` (already fixed) | Kept as regressions |

## Consumption guarantee

`OwnedProposal` is an opaque token with no public plan field and no `copy`. The only public unwrap is `revealIfOwned(token, liveSampler)`, which re-checks the live owner and sealed capability/worldEpoch before returning `RevealVerdict.Revealed`. Same-module `internal unwrapPlan()` remains a Lab residual; production `app/src/main` is not wired to this gate (stage G still requires a separate decision to force all callers through it).

## Deterministic mid-propose races

`StageCResidualHardeningTest` blocks inside a hooked observation list until another thread performs STOP (epoch bump), `cancel`, or rebind, then asserts `Rejected` for the sole public `proposeIfOwned(owned, () -> LiveState, …)` entry.

## Residual risks (not fixed here)

- Direct `GoalReasoningCore.propose` bypass outside this gate.
- Post-`revealIfOwned` window before a caller acts.
- `LiveState` is still caller-reported and carries no task id.
- Forcing production/AgentRuntime through this gate needs an agreed architecture decision.

## Reproduce

```bash
bash scripts/test_stage_c_real_shadow_continuity_jvm.sh
```
