# CELL-07 test harness — 2026-10-14

Base: 013dc8b78229b37b2d98693753b846db5c938d4b, branch cell-07-memory-module-interfaces.

Source changes only. JVM compiler/test execution, git diff --check, Android build and device tests were NOT run: this session has GitHub API access but no authorized independent execution environment. No club computer shell commands were used for this change. No Actions were dispatched; no PR was merged.

Run in a prepared separate environment:
`bash cell-research/cell-07-memory-contract/test-jvm.sh`
Requires Kotlin 1.9+ and Java. Compiles every research main/test Kotlin file and fails on any check or compiler error. No Android or Gradle dependencies.

11 executable scenarios cover default/explicit OFF, in-flight OFF, stale ON-OFF-ON, candidate/exact-version/replay/revoke, nonconfirmed statuses even under permissive policy, policy-time invalidation, DELETE, WIPE, deletion reenable, context versus permission boundary and result/limit handling.

Fixed source defects: duplicate MemoryBridgePolicy with inconsistent methods; missing MemoryResultStatus. Added controlled provider-to-result bridge and post-policy epoch checks. Confirmation interface now requires an expected candidate version. Generation guard starts OFF, synchronizes transitions, blocks enable during deletion and supplies explicit wipe/completion transitions.

Limits:
- Store is an in-memory TEST FAKE. It does not prove durable deletion, process-death recovery or trusted user confirmation.
- Confirmation interface itself cannot authenticate a caller. Production needs a separate trusted adapter.
- Permission test establishes the API/data boundary only; it does not prove downstream reasoning will ignore malicious context.
- Returned context may become stale after return. The consumer must capture/recheck the epoch at final publication; no production consumer is connected.
- Scope/expiry timestamps, persistence and multi-threaded publication are not validated here.
- No production, OwnerGate or Android action changes. Module remains outside root Gradle configuration.

Existing root handoffs concern documentation migration/runtime work, not CELL-07 completion.
