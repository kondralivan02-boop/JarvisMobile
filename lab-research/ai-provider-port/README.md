# AI provider selection research (OFF in JarvisLab)

Pure Kotlin research for optional local/remote reasoning-provider selection.
Does not implement an LLM adapter, local inference, remote connection, token
storage, UI consent, Android actions or OpenAI removal.

Run: `bash lab-research/ai-provider-port/tests/run.sh` (JDK + kotlinc).

Safety:
- `JarvisAiProviderBoundary.LIVE_WIRING_ENABLED=false`; no runtime call sites.
- Default routes only to one ready local backend; ambiguous catalog fails closed.
- Remote provider requires explicit ID, local-only OFF, affirmative consent and network.
- Choice is not an execution permission or data-transfer consent proof. A future
  call-site must revalidate consent and data redaction before any network request.
- No cloud fallback on error; no microphone, memory, account or device access.

Architecture decision: `docs/architecture/ADR-003-AI-INDEPENDENT-JARVIS-20261017.md`.
