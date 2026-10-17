# JarvisLab Cognitive Core: shadow intent evaluation (offline prototype)

**Status:** isolated, **disabled in production**. No `app/` edits, Android permissions, model or network calls, persistence, background services or changes to `scripts/build_lab.sh`. No execution of Android actions. Does not touch CELL.

This implements a deliberately small piece of Cognitive Core Roadmap Stage 04: compare a frozen baseline's *precomputed typed* intents against a candidate and synthetic expected outcomes, without feeding any result back into the actual command path. It deliberately does **not** classify speech, collect history or run a planner. Only counts and safety flags are returned, not raw speech or names. A favorable score means **eligible for human review**, not permission to enable an experiment or to override `OwnerGate`.

The comparator rejects empty or >128-case batches. A candidate is not eligible for review if it changes any previously correct case into an error, removes any camera/screenshot negation or ambiguous capture marker from baseline or expected policy, or fails to improve at least one case. Such aggregate comparisons are deterministic and intentionally stricter than statistical acceptance; they cannot prove correctness for unseen inputs or device behavior.

### Host verification

From repository root:

```bash
bash lab-research/shadow-intent/test-shadow-intent-jvm.sh
```

The script compiles the **real** production `CommandIntent.kt` types plus this isolated evaluator and synthetic fixture cases on a regular JVM. It never launches the Android app. JVM PASS is not `assembleLab` or an A52 device test.

### Next integration gate

Before considering any candidate in Lab: capture a privacy-reviewed, non-secret, manually labelled regression corpus; freeze and review expected outcomes; include false-positive negatives; perform policy review and isolated Gradle build. Do not automatically collect user speech or pull it from diagnostic storage. Do not enable new candidate routes or Android actions on the strength of shadow scores.

### Synthetic, manually labelled baseline corpus

Run `bash lab-research/shadow-intent/test-shadow-intent-jvm.sh` for both the
original typed-intent evaluator tests and the 32-case synthetic classifier
baseline test.

This small, fixed set of **fictional** Russian instructions is author-created
and contains no user speech, names, transcripts, logs, device data or private
messages. Its expected `CommandIntent` values are manually specified test cases,
**not** reviewed by the owner, permissions or model-generated predictions. It compiles against the
real production `CommandIntent.kt`/`IntentClassifier` but does not change them.

Baseline on the fixed fixture set: **27/32 correctly typed**, **5/32**
false-positive action classifications where a person is **asking about** a
command or term instead of **issuing** that command. All seven expected
capture ambiguity/negation safety markers are preserved in this small fixture
set. The failure count is a characteristic of a *hand-picked synthetic suite*,
**not** a real-world accuracy rate, probability estimate, or measured safety
of the Android action path. The baseline is deliberately compared with itself
so the evaluator cannot pretend a better candidate exists; it always reports
`eligibleForHumanReview=false`. The test prints aggregate counts only, not
spoken text. The case labels and sample strings are in the source test by
design, not harvested from user or device logs.

The five known false-positive fixture IDs are `knowledge-alarm`,
`knowledge-timer`, `quote-call`, `discussion-timer`, and
`knowledge-screenshot`. The fixture snapshot intentionally detects drift in
this **unmodified baseline**; when a future classifier change is explicitly
proposed, review and update the expected known-mismatch snapshot separately.
This does **not** authorize automatic routing or a production fix. A future
candidate must be evaluated on a frozen, consented corpus, including wider
negative controls and safety-policy review before any integration.
