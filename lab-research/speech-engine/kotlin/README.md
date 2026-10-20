# Jarvis Speech Engine E2 — isolated Kotlin/JVM coordinator

Lab research source, outside every Android/Gradle source set. `enabled` defaults
to `false`; no application code constructs this coordinator. No models, Android
actions, permissions, CELL or production components are added or changed.

## Execution and resource contract

- One accepted turn follows `IDLE → LISTENING → PROCESSING → SPEAKING → IDLE`.
  There is no task queue, executor, polling or retry loop in the coordinator.
- `SpeechAsr`, advisory-only `SpeechResponder` and `SpeechTts` create typed,
  unstarted `SpeechTask` objects. Construction must be bounded and acquire no
  audio resource. `start`, `cancel` and port `close` must return promptly.
- A terminal result begins release of the current task. The next phase starts
  **only after** `cancel(released)` acknowledges actual resource release, including
  completion of any in-flight start/native use. Cancel-before-start must prevent
  that task from starting. Adapters own these guarantees; the coordinator cannot
  forcibly terminate native inference.
- STOP invalidates the generation before requesting cancellation. Late, duplicate
  and reentrant callbacks are ignored. `STOPPING` rejects new turns until release.
  A failed cancel retains the lease; another explicit STOP can retry it.
- `SpeechAudioGate` owns the entire half-duplex cycle, including processing. The
  default gate is process-shared among these experimental coordinators. No new
  listening starts during TTS, and a replacement instance cannot overlap a turn
  still releasing its resources. The gate is separate from Android `PcmCapture`.
- `close()` blocks new work immediately. It reaches `CLOSED` only after task
  release and successful closure of all three owned ports. Failed cancellation
  or port closure leaves `STOPPING`; another `close()` retries only unfinished
  cleanup. Share the gate, not adapter instances. No transcript is logged or
  interpreted as authorization.

Adapter code is never invoked under the state monitor. A pending factory/start
cannot block STOP from invalidating the turn. If an adapter never acknowledges
release, the experiment remains blocked with one outstanding turn rather than
allowing another microphone/playback owner or accumulating tasks.

## Relationship to current Android code

The existing `HearingEngine` already provides worker-confined native ASR and
generation-bound cancellation; `PcmCapture` owns its actual microphone lease.
`VoiceController` and `VoiceForegroundService` own Android TextToSpeech,
utterance IDs, Handler callbacks and lifecycle shutdown. Their contracts are not
direct substitutes for a typed, unstarted task with release acknowledgement:
notably HearingEngine cancellation can precede completion of native work.

This stage does not wrap or duplicate their model/capture implementations.
Future Lab adapters must bridge actual completion to `released`, respect Android
thread affinity and coordinate with the existing microphone lease. They require
separate integration tests. The Python E1 prototype and scorer remain unchanged.

## Reproduce JVM verification

With already installed JDK 17+ and Kotlin compiler (no downloads/installation):

```powershell
./lab-research/speech-engine/kotlin/run-tests.ps1 -Kotlinc /path/to/kotlinc.bat -Java /path/to/java.exe
```

Set `JAVA_HOME` for that shell to the intended JDK if the compiler launcher needs
it. The script writes only `speech-coordinator-tests.jar` next to itself; the JAR
is ignored by Git. Compilation and test failures produce a nonzero exit.

Equivalent commands on a prepared Unix host:

```bash
kotlinc lab-research/speech-engine/kotlin/src/SpeechCoordinator.kt lab-research/speech-engine/kotlin/tests/SpeechCoordinatorJvmTest.kt -jvm-target 17 -include-runtime -d /tmp/speech-coordinator-tests.jar
java -jar /tmp/speech-coordinator-tests.jar
```

Verified on Windows with Kotlin 2.4.21 and Temurin JDK 17.0.20.1: **26 JVM
scenarios PASS**. Tests use explicit result/release callbacks, latches and bounded
future waits; correctness does not depend on `sleep`. They cover full/cancelled
cycles, all STOP stages, stale generations, asynchronous release, multiple
instances, duplicate/reentrant/synchronous results, errors, cleanup retries,
concurrent START, and STOP/close racing factory/start.

Android BUILD: **NOT RUN**. DEVICE TEST: **NOT RUN**. Native model quality,
process death, Android lifecycle, battery/latency and licensing of future weights
remain outside this JVM result. A model that cannot be stopped cannot safely be
replaced before its task acknowledges release.
