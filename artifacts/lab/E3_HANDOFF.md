# Э3 Handoff — after Э2.5 runtime binding

**From:** `experiment/lab-cognitive-e2-5-runtime-binding-20261019`  
**Parent Э2.4 HEAD:** `9dd981546135dd244ae046db1aba76801da28f73`  
**DEVICE VERIFIED:** NO · **BUILT:** NO · **Э3:** HOLD · **PR:** none

## What Э2.5 closed (D1–D3)

1. **D1:** Production `replaceTaskStateSourceForTests` never mutates — returns `TASK_SOURCE_REPLACE_FORBIDDEN`. Task source is a **private fixed** `RuntimeTaskStateSource` inside the port.
2. **D2:** `resetProvidersForTests` clears only session/world/volume — never clears task-source identity or unlocks a token. `issueTaskStateBindTokenOnce` always returns null.
3. **D3:** No first-caller token mint / lazy foreign bind. AgentRuntime checks `isRuntimeTaskSourceBound()` (identity) → else `TASK_SOURCE_NOT_RUNTIME_BOUND`.
4. **Isolated harness:** `CognitiveShadowPort.isolatedForTests()` is a separate engine; only it may replace its own source for `TASK_SOURCE_REPLACED` races. Cannot mutate production.

## Visibility note (not a trust boundary)

- `internal` is **not** relied on for security: same-module JVM tests see `internal`.
- Private: `RuntimeTaskStateSource`, `Engine`, `Isolated` constructor, SEAL.
- Public production stubs that refuse: `installTaskStateSource`→false, `replaceTaskStateSourceForTests`→FORBIDDEN, `issueTaskStateBindTokenOnce`→null, `bindTaskStateSource`→BIND_FORBIDDEN.
- Public: `isolatedForTests()` / `Isolated` methods (isolated only).

## JVM evidence

- shadow **pass=35 fail=0 inconclusive=0**
- Mandatory: foreign register, production replace forbidden, reset/recapture, isolated TASK_SOURCE_REPLACED, parallel shouldContinue, normal VerifiedSeen

## What Э3 must do (HOLD)

1. Owner decision on live execution from `factEligible` VerifiedSeen only.
2. Trusted device provider only via unmintable `DeviceTrustToken`.
3. diagnosticsLab APK only on owner request.
4. Protected components untouched.

## Residual risks

- `Isolated` is public API in src/main (by design for JVM/lab); misuse cannot alter production source but can confuse callers who use Isolated instead of AgentRuntime.
- JVM reflection can still reach private fields — not treated as a security mechanism.
- Direct `GoalReasoningCore.propose` residual; live ActionEngine not connected.
