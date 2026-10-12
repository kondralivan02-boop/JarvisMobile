# Agent UI for a phone — approved UX direction (2026-10-12)

Status: **DESIGN SPEC APPROVED; ANDROID IMPLEMENTATION NOT STARTED IN THIS BRANCH**.

Cross-agent integration coordination: [GitHub issue #19](https://github.com/kondralivan02-boop/JarvisMobile/issues/19).
Read it before modifying Android app source or assigning memory-related UI work.
The CELL-05.7 research branch is intentionally separate; memory is not in any Lab APK yet.

This branch is deliberately based on `fix/hearing-offline-voice-20261012` at
`f7651121b1893fc087b8db9558444113ca30362b`. Never silently merge
uncompiled security patch `fix/confirmed-ui-target-gate-20261012` or the
separate "Клетка" experimental memory branch.

## Device and rationale

Target physical device: Samsung Galaxy A52 SM-A525F, Android 14, portrait,
4 GiB class RAM. This is **a phone, not a tablet**. Prior mockups were
overloaded with boxes, metrics, fake memories and hard neon lighting.
User has interior-design experience; desired result must be composed,
soft, readable and deliberately quiet, with one visual focal point.

### Approved visual hierarchy

1. The central soft-blue **voice orb** is the only decorative focal point.
2. The **primary microphone control** is reachable near the **bottom-right**
   with the user's right-hand index finger (user is left-handed but holds
   phone in the right hand). Target >= 56 dp, hit area >= 48x48 dp.
3. Keyboard/manual text entry is adjacent near the bottom-left.
4. Only 0–3 *genuinely implemented* everyday shortcuts may remain visible
   on the home screen; everything else is hidden behind navigation.
5. Icon-first, slim, subdued **left drawer**, entering from the left when
   tapped or swiped left-to-right, closing on outside tap, Back or swipe.
   Icons must have Russian TalkBack content descriptions; icon-only does not
   mean inaccessible. Avoid always-visible drawer in active voice focus mode.
6. No hard-coded visible "Jarvis" heading. The assistant's name may change.
   A generic small status heading or no title is preferable.
   **Do not alter the existing wake grammar** in this UI task.

### Calm visual language

- Near-black blue background, not featureless absolute black.
- One muted blue/cyan accent; avoid saturated pink/green icon mosaics.
- Soft glow only at the orb and active microphone, restrained blur;
  do not make the rest of the screen compete.
- No dense grids, fake AI/CPU graphs, made-up location, fabricated
  history/success receipts, or speculative personalized "memories".
- Comfortable typography and contrast; few lines of copy, large touch
  targets and appropriate window insets including gesture navigation.

## Screen structure

### Idle / home

- A minimal top bar: status shown only if verified, small settings access.
  No brand-name lock-in and no claim of being online from a saved session.
- Slim left hidden navigation drawer: home, existing conversation/history,
  supported commands/apps, settings, diagnostics. "Memory" may be a
  clearly marked unavailable/experimental placeholder ONLY if implemented;
  prefer to omit entirely until "Клетка" actually persists experience.
- Center focal orb in a quiet static state; adjacent short status from
  real voice service (off, starting, listening, busy, speaking, failure).
- Bottom dock kept above Android gesture navigation: keyboard, primary
  microphone (right), optional cancel/voice-mode switch that clearly
  distinguishes dictation from persistent foreground voice mode.
- Existing text chat, attachments, model selection, owner/accessibility
  setup, diagnostics, screenshots and settings remain reachable and usable
  through dedicated panels; never delete them merely to reduce clutter.

### Activated voice focus

Upon tapping the persistent-voice control, transition to one focused view:
- Main home cards, message previews and secondary controls disappear.
- The **same** orb moves/scales to the center with subtle, smooth motion;
  only real status line, orb, microphone/stop and accessible Back remain.
- Drawer is closed; optional edge affordance does not overlap the orb.
- When foreground voice service confirms START, display listening.
  If permission/start fails, show a truthful error and return to safe idle.
- For one-shot dictation via existing bottom `VoiceController.listen()`,
  use the **same visual language** without falsely marking the background
  foreground service as active; return to keyboard/text on completion.
- Voice visualization reacts to actual observable states. PCM-level meter
  only when an existing authorized stream can safely expose RMS/peak;
  do not start an extra AudioRecord, save audio, or invent waveform values.
  A mild non-amplitude state animation is acceptable when signal levels
  are not exposed.

### Voice states and animation

Use a small explicit UI state model (IDLE, STARTING, LISTENING,
DECODING, EXECUTING, SPEAKING, STOPPING, ERROR), updated from
`VoiceForegroundService` and `VoiceController.onStatus` with careful
lifecycle ownership. Do **not** infer all states from the single
`VoiceForegroundService.serviceRunning` Boolean, which only means the
service is running. Prefer a minimal process-local observer/callback
with no Activity leak or sensitive raw text.

Animation: max ~200–300 ms transitions for view changes,
subtle pulse only in listening/speaking states, low-frequency/
event-driven updates. Respect Android animator duration scale and
"remove/reduce animations" accessibility settings. At zero animation
scale switch states instantly. Clean up on onPause/onDestroy.

## Existing implementation points (read actual HEAD before editing)

- `app/src/main/java/io/jarvis/mobile/MainActivity.kt`: currently a
  ~1,530-line imperative programmatic `LinearLayout` UI
  (`buildUi()`); top "Jarvis" label, top voice mode button,
  hidden settings panel with Lab hearing switches, transcript
  ScrollView and bottom row (+, EditText, one-shot 🎙, Send).
- The Activity uses `toggleVoiceMode()` / `startVoiceMode()` /
  `waitForVoiceModeStart()` / `waitForVoiceModeStop()` for
  `VoiceForegroundService` persistent recognition; it uses
  `VoiceController.listen()` for one-shot dictation.
  Keep the two paths separate.
- `VoiceForegroundService.kt`: `serviceRunning` is a coarse
  state flag; foreground service receives ACTION_START/ACTION_STOP/
  ACTION_CANCEL_COMMAND and owns microphone/TTS lifecycle.
  Do not edit hearing or owner authorization for UI convenience.
- `ConversationStore.kt` provides encrypted conversation history,
  NOT verified Android action receipts or long-term "Клетка" memory.
- `TaskEvidenceLedger.kt`, `CompletionVerifier.kt`,
  `VoiceTaskTrace.kt` define evidence; avoid invented success.
- Android currently uses platform `Theme.Material.NoActionBar`;
  no Jetpack Compose dependency. Prefer small native Views/Canvas
  and existing Gradle dependencies rather than adding large UI frameworks.

Potential decomposition for Codex (suggestion, not a requirement):
`ui/AgentHomeView.kt`, `ui/VoiceOrbView.kt`,
`ui/AgentUiState.kt`, `ui/AgentSideDrawer.kt`.
Keep UI responsibilities outside MainActivity where practical, but
avoid gratuitous architecture rewrites.

## Safety, performance and rollout

- Implement first as a **Lab-only opt-in view**, default OFF, with a
  reliable switch back to the old functional UI. Source of truth remains
  real Android services, not the new visual state.
- Do not bypass `OwnerGate`, confirmation tickets, user consent,
  accessibility restrictions, RECORD_AUDIO checks or cancellation.
- Never place recognized user speech, replies, secrets or tokens
  in system notifications, logs or unencrypted persistent UI state.
- Do not ship large video/GIF loops or store raw PCM for the orb.
  Avoid constant redraw when voice is off; target A52 memory/battery.
- No fake active voice indicator while microphone permission is denied.
- Support portrait rotation/recreation, Activity background/foreground,
  process death, dark colors, large font and TalkBack.
- Notification/voice service may run with UI hidden; stopping only
  affects service through existing explicit actions.

## Acceptance checks (must be executed, not merely described)

1. Read `AGENTS.md`, `DEVELOPMENT_RULES.md`, check actual branch/HEAD.
2. Host/static UI state tests: startup/shutdown/error/recreation,
   rapid tap/reentry, two distinct dictation vs foreground modes,
   drawer open/close/Back/outside touch, reduced motion, no fake
   success or duplicate microphone capture.
3. Run existing voice cancellation, local-only routing, security,
   confirmation, hearing integration and UI contracts.
4. If Android SDK is available, run `./gradlew :app:assembleLab
   :app:lintLab`, and real screenshot/layout inspection at A52
   viewport and increased font scale.
5. Verify owner-bound Lab signing, package ID
   `io.jarvis.mobile.lab`, APK SHA-256 and rollback to prior
   owner-bound signed APK before offering install. No GitHub Actions.
6. Check Accessibility before any on-device test dependent on UI.
7. Distinguish IMPLEMENTED / TESTED / BUILT / DEVICE-TESTED /
   UNVERIFIED / BLOCKED honestly.

Explicitly leave currently installed `2731cb8` APK untouched until
a newly compiled, signed, verified Lab build exists.
