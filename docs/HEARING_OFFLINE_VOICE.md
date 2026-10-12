# Lab voice local-only mode

Baseline: hearing-engine 2731cb8; this development branch also includes the
separate SSE diagnostic fix 98ad772. Stable variants and OwnerGate unchanged.

In Lab Settings, "Только локальные голосовые команды (без OpenAI)" defaults
OFF. Restart the voice service after changing it. With the mode already enabled
before app launch, MainActivity also skips its unsolicited OpenAI model catalog
request. Explicit ChatGPT sign-in and typed cloud messages remain available. When enabled, the voice
service skips automatic OpenAI model catalog lookup at creation and blocks
unmatched spoken commands before session refresh or cloud action planning.
A CLOUD_DISABLED/BLOCKED trace entry marks the rejected command. Exact local
actions retain owner checks, safety gates and honest completion evidence.

This guards OpenAI calls from the voice service, NOT cloud traffic in chat UI
or potential Android system SpeechRecognizer network calls. To test only
local speech, enable local hearing and consider disabling system STT fallback.

Exact offline routes added for general Settings, Internet, Bluetooth, Display
and Sound settings using existing Action types. Generic Settings uses existing
OpenApp("Настройки") but ActionEngine dispatches the exact target with Android
Settings.ACTION_SETTINGS, without relying on a launcher label.
Launching settings is not proof that the expected screen is visible.

The A52 sample "дади в настройки" is recognized incorrectly; that phrase is
deliberately NOT interpreted as a command. No fuzzy ASR postprocessing
or expanded wake aliases have been added.

Validation: bash scripts/test_voice_local_only.sh (targeted host Kotlin and
static wiring). Android compile, signed APK and device behavior remain
unverified until executed.
