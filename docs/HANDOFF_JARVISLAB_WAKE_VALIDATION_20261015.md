# User wake name: cloud validation and device handoff

Input commit: `f9bca7d452ea480ea8caf7010ebe5ae59936411e`.

Confirmed integration defect: VoiceController delivers one-shot recognition to
MainActivity.send(), whose STOP matcher omitted the selected Lab name. A custom
name followed by STOP could reach normal planning instead of cancelling before
authentication/busy checks. The UI now passes VoiceWakeNameStore.selectedName,
matching the foreground service. Non-Lab returns null and retains its grammar.

Three old validators required exact pre-custom-name signatures. Updated them
to require the actual selected-name argument and preserved ordering checks.
The UI cancellation guard now explicitly rejects a missing matcher (index -1).
validate_user_wake_name.py includes a regression for the one-shot/UI call site;
it was observed failing before the production fix.

`test_voice_wake_name_store.sh` compiles the actual preference adapter, wake and
STOP parsers with small Android/BuildConfig stubs. Ten scenarios cover defaults,
save, new-context read, repeated/wake-only calls, live name change, STOP, invalid
names, failed commits, reset and non-Lab isolation. This is host evidence, not
Android SharedPreferences/process-death or acoustic testing.

Foreground local Silero/Zipformer and Android SpeechRecognizer results both
enter onResults and the same selected-name parser. No acoustic model, grammar,
permission, owner binding, CELL state or action budget was changed. The local
backend is sherpa-onnx with Vosk Zipformer weights, not a separate Vosk runtime.
Arbitrary/Latin names can be misrecognized; a text-parser PASS cannot prove ASR.

Device handoff: enable JarvisAccessibilityService after update, verify OwnerGate
AUTHORIZED and CELL OFF. For Джарвис and at least Рико/AI, count wake-only,
wake+flashlight, repeated wake, bare/custom STOP, mid-sentence negative trials,
misses/false activations and response times separately in local and system STT.
Change the name while voice is active, stop/restart voice, and restart the app.
Check one-shot mic custom STOP as well. Do not record raw PCM or personal data.

No cloud device is attached. DEVICE TEST NOT RUN. Google Drive upload is BLOCKED:
this session exposes no Drive connector/upload capability. Preserve the real
local APK and verified private GitHub copy; manifest must mark Drive BLOCKED.
Final build metadata and mirror readback results belong to the versioned
release manifest, without owner hashes or signing secrets.
