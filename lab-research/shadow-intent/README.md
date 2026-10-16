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
