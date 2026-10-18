# LB-01 execution design and evidence plan

Base: `5428569206f968341d5ffe54c336f267579ca8bb`, research branch only.
Approved scope: `CODEX_LB01_TASK.md`; no additional product redesign.

1. Preserve v0 bytes and reproduce its unsafe baseline. Build versioned synthetic
   train/dev/frozen/safety/regression splits with immutable checksums before training.
2. Train a small character embedding + temporal convolution + pooling network,
   with separate capability and speech-act heads, using NumPy and own random weights.
   No pretrained model, API, user data, or paid compute. Compare quantized inference
   with v0, measure actual host latency/RSS, and test export/reproducibility.
3. Only a nondegenerate candidate with zero safety proposals may reach a Lab-only
   read-only bridge to the existing GoalReasoningCore. Kotlin catalog owns capability
   bindings. No dispatcher, completion claim, permissions, or fabricated observations.
4. Conditional Android wiring is opt-in, OFF by default, worker-thread only,
   bounded input, cancellation/epoch checks and transient memory. It cannot replace
   existing LocalCommandRouter/planner. If gate fails, leave integration blocked.
5. Run relevant regressions, Android build/lint only if integration gates pass.
   Record all failures, seeds, model/data hashes, real host metrics and device limits.

Training and evaluation data are developer-authored synthetic examples, NOT an
independent language benchmark. Frozen labels are stored for evaluation only;
training/tuning code must not read them. Policy filters veto hazardous syntax;
they are not claimed to be neural understanding. Local model never grants authority.
