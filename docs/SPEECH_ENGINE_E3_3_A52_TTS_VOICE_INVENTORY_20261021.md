# Samsung A52 E3.3 TTS voice inventory classification (Lab-only)

Observed on Samsung Galaxy A52, Android 14, Lab v9:
`TTS_NO_OFFLINE_RU_VOICE` while the system Samsung TTS example speaks.

The system sample does not prove that the Android `TextToSpeech.voice` or
`voices` API advertises an offline Russian voice. No runtime voice inventory
was captured, so the precise engine behavior is still unknown.

## Change
Retain strict offline Russian voice admission and the existing release-witness
protocol. When no suitable voice is exposed, emit the original generic code first and then a more specific constant-only
diagnostic reason. The diagnostic Activity displays the last reason, so the
specific reason must be emitted last:
- `TTS_RU_NETWORK_ONLY`: the API advertises Russian only with network-required voices.
- `TTS_VOICE_LIST_UNAVAILABLE`: the enumerated voice list is null.
- `TTS_VOICE_LIST_EMPTY`: the enumerated list is empty.
- `TTS_RU_OFFLINE_NOT_EXPOSED`: the list exists but exposes no suitable offline RU voice.

Do not log voice names, package IDs, speech text, user identity or network
metadata. This is a diagnostic change, **not** proof of a Samsung bug, not a
workaround to silently use network TTS, and not a fix for audible output.
The existing `ru-RU` test locale remains confined to the Lab speech adapter;
future production localization must select locale from an explicit language
profile with per-language offline availability checks.

## Verification required
`bash scripts/test_speech_playback_host.sh`, speech regression tests,
`git diff --check`, Android `:app:assembleLab :app:lintLab`.
Do not claim device pass until signed APK is tested on the A52.
