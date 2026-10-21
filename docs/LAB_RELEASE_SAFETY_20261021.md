# Lab v10 signing and LOCAL_APP release gate

Base `4f0eaedf39c8e4d714e89b7151ddf47c98fded88`, no TTS/model/CELL/cognitive changes.
Policy: `LOCAL_AUTHORITY_PROVIDER_POLICY_20261020.md`.

## Identity evidence

The old v7 Android Debug certificate `50f25d94...d026610` is not the release key.
The actual published v9 APKs `f85a3e1` and `258f7609` verify under certificate
`297a3d23843cc7314f6b0337cf953456c96535081ca05d3ac2d9fe651e132d8b`.
`scripts/lab_release_reference.json` pins that public certificate and records
the v9 reference binary hash. The gate still requires the previous signed APK;
two APKs signed with another matching key cannot substitute for this identity.
The published v9 reference is not an extraction/attestation of the installed
phone APK. Device update/runtime verification remains a separate step.

No new keystore is created. Signing uses existing protected file selectors:
`JARVIS_LAB_KEYSTORE`, `JARVIS_LAB_KEY_ALIAS`,
`JARVIS_LAB_KEYSTORE_PASSWORD_FILE`, optionally `JARVIS_LAB_KEY_PASSWORD_FILE`.
Never pass passwords as literal command arguments or commit those files.

## LOCAL_APP

Lab already allowed local commands without a device/account binding.
DeviceIdentity's constructor previously only retained Context; it did not
create a keystore key until fingerprint access. Lab now avoids even that
unnecessary object. Non-Lab still constructs the identity eagerly and retains
its former enrollment/locked authorization behavior. Host tests count both
construction and fingerprint accesses, test null-session LOCAL_APP, and retain
stable/diagnosticsLab denial scenarios. AndroidOperationAuthority, permissions,
confirmation tickets, cancellation and screen/target checks remain unchanged.

## Release flow

Raw `:app:assembleLab` output (including default Android Debug signing) is only
an **intermediate build artifact**, never an installation/update release claim.
`scripts/build_lab.sh` runs existing checks/build, then requires the previous APK
and protected signing selectors. It no longer copies/replaces a fixed
`artifacts/lab/JarvisLab.apk` or silently accepts a changed/default debug key.
It writes a commit-specific no-clobber release under `.local/releases/` or the
explicit `JARVIS_LAB_ARTIFACT_DIR`. Existing artifacts are preserved.

From a clean committed checkout with prepared JDK17/SDK37:

```bash
export JARVIS_LAB_PREVIOUS_APK=/secure/previous-Lab-v9.apk
# Set the four signing file/alias selectors in the authorized environment.
bash scripts/build_lab.sh
```

For a prebuilt input, use `scripts/sign_lab_apk.py --apk INPUT --previous OLD
--output NEW --input-sha256 INPUT_SHA256 --build-ref FULL_HEAD_SHA`. The script
compares the keystore's **public** certificate before signing, aligns a temporary
copy, signs with that same key, runs the full release gate, and only then creates
NEW atomically without overwriting another file. A failed gate leaves no final
release APK. The input and old APK are never modified.

Standalone full verification:

```bash
python3 scripts/verify_lab_release.py --previous OLD.apk --apk NEW.apk \
  --expected-sha256 FINAL_SHA256 --expected-build-ref FULL_HEAD_SHA
```

Full gate requires valid v2 signature, the pinned previous signer, exact Lab
package, non-downgrade version, empty compiled OWNER_* fields, clean exact HEAD
and BUILD_REF, compiled LOCAL_APP/identity guard, compiled operation/ticket/STOP/
permission/lock/native-dispatch references, existing source authority validators,
ZIP/alignment/integrity and a bounded scan for known key containers, private-PEM
material and recognizable token formats. Errors return exit 3 / `RELEASE BLOCKED`
without printing APK strings, credential contents or raw tool stderr.

`verify_lab_update.sh OLD NEW` is deliberately narrower: signer/package/version
compatibility only; it prints **UPDATE COMPATIBILITY PASS**, not RELEASE PASS.

## Tests and limits

`python3 tests/test_lab_release_gate.py` exercises the real validation functions.
With `JARVIS_TEST_PREVIOUS_APK` (signed v9) and `JARVIS_TEST_DOWNGRADE_APK` (signed
v8), it also invokes the real SDK-backed update gate. Missing SDK fixtures are
reported SKIP, never Android PASS. The old checker accepted this signed downgrade;
the new checker rejects it. Local authority construction regression was likewise
observed RED before changing OwnerGate and GREEN afterward.

Compiled call references and source/JVM tests are structural/regression evidence,
not proof of runtime behavior or a defense against deliberate malicious compiler
or gate edits. Secret detection covers known formats/containers, not arbitrary
hidden strings. A valid signature alone does not prove compatibility with an
unread installed phone version. A52 and other-device behavior, permissions,
screen-lock/STOP and audible TTS require real device testing. No Actions, automatic
installation, new signing identity or claim of DEVICE VERIFIED is introduced.

The first real APK scan correctly stopped publication but falsely classified the
`sk-` substring of a Vosk model name in its license notice as a token. Plain-text
formats now use a lexical token boundary; DEX/native/binary scanning remains
unbounded so an ASCII length prefix cannot hide a real token. Separate regressions
cover the license name and length-prefixed token. No path/secret-scan allowlist
or removal of the model license was used.
