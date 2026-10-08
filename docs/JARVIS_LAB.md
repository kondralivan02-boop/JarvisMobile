# Jarvis Lab: parallel install, separate owner identity

The stable app has Android application ID `io.jarvis.mobile`.
The **Lab** build uses `io.jarvis.mobile.lab` and the visible launcher label
**Jarvis Lab**. It is a separate installation. Do not uninstall or replace the
stable app to install Lab.

From an Android SDK/JDK 17 build environment, use:

```bash
bash scripts/build_lab.sh
```

Or build directly:

```bash
JARVIS_BUILD_REF="$(git rev-parse HEAD)" ./gradlew :app:assembleLab
```

The APK must identify itself as `io.jarvis.mobile.lab` when checked with
`apkanalyzer manifest application-id`. The script verifies the Android APK
signature and writes an SHA-256 file.

## Identity and permission isolation

Lab has its **own** private application data, AndroidKeyStore identities, saved
OpenAI session, Accessibility service, microphone and notification permissions.
It cannot reuse the existing stable app's owner-device hash, because the
fingerprint includes `context.packageName` and an app-specific Keystore key.

For initial enrollment, omit both `JARVIS_LAB_OWNER_*` hashes: Lab will run
in `ENROLLMENT_ONLY` mode and **will not execute Android actions**. Obtain
Lab's own device fingerprint from its diagnostic UI, then make a separately
owner-bound Lab build with BOTH environment variables:

```bash
export JARVIS_LAB_OWNER_DEVICE_SHA256="<Lab 64-hex device fingerprint>"
export JARVIS_LAB_OWNER_ACCOUNT_SHA256="<64-hex account fingerprint>"
bash scripts/build_lab.sh
```

Never store these values in source control. Do not copy the stable
`JARVIS_OWNER_*` variables into Lab. If installing a new Lab build on top of
an existing Lab build, preserve the Lab signing certificate.

## Device safety

Android may disable Accessibility after install. Enable **Jarvis Lab control**
only when testing Lab, and check Runtime Self-Test before UI-dependent tests.
Do not run both apps' continuous voice modes concurrently: both compete for
the microphone and can otherwise respond to the same wake word.

The old stable APK remains unchanged. This branch only adds a new build variant.

## Updating an existing Lab installation

Before distributing a new Lab APK as an **update**, compare it with the previously
installed release, for example `JarvisLab-021e893.apk` from the private
`artifact/lab-021e893` branch:

```bash
JARVIS_LAB_PREVIOUS_APK=/path/to/JarvisLab-021e893.apk bash scripts/build_lab.sh
```

The optional verification fails closed if the package ID or signing
certificate SHA-256 differs. Lab uses Android's debug signing unless configured
otherwise; a newly provisioned build environment may generate a different
debug key. In that case **do not call the new APK an in-place update**, and do
not uninstall Lab without explicit user consent (its private state will be lost).
The stable `io.jarvis.mobile` APK is unrelated and must remain untouched.
