# Local bootstrap build attempt — 2026-10-04 (Europe/Moscow)

Source revision: `8a67dee9479f8d7c6e23945c8b4e45a4667a62d9`.

## Verified results

- Restored all 55 repository blobs through the authenticated GitHub connector; every blob matched its Git SHA-1. Direct git clone lacked credentials in this execution environment.
- JDK 17.0.20 was available.
- `python3 scripts/validate_build_doctor.py`: `Build doctor OK`.
- Downloaded Gradle 9.6.0 distribution. SHA-256: `bbaeb2fef8710818cf0e261201dab964c572f92b942812df0c3620d62a529a01`, matching the project pin.
- Actually invoked `./gradlew --no-daemon --stacktrace :bootstrap:assembleDebug`. Initial direct Java networking failed with `UnknownHostException: services.gradle.org`.
- Using the execution environment's configured HTTPS proxy allowed Gradle to start. Proxy ports are per execution; do not hardcode them or commit them into project settings.
- A subsequent `--info` attempt evaluated settings, loaded `:app` and `:bootstrap`, and reached root-project plugin configuration.
- The concrete dependency error was: `Failed to get resource: HEAD. [HTTP 502: https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/9.4.1/gradle-9.4.1.pom)]`.
- Android command-line-tools HEAD returned 200, but full download first returned 502. Retry obtained 153110256 of 181833628 bytes before timeout. Two resume attempts returned 502. The partial ZIP is NOT a verified SDK installation.
- Stopped the build attempt after recording the dependency failure. No Android compilation task completed and no bootstrap APK exists.

## GitHub Actions check

Latest observed run remained `37151529021`, job `111286248565`, failed before Checkout. Raw jobs API returned `steps: []`, `runner_id: 0`, empty runner name. Earlier documents represented the absent steps as null. No new Actions run was created during this investigation.

## Next step

Complete verified Android SDK installation and resolve Android Maven dependency access, then run `:bootstrap:assembleDebug` again. Gradle itself now has a verified local distribution, but local caches are transient. No product source or build configuration was changed. Feature freeze remains in force; no APK or device-test success is claimed.

## Later continuation in Work — supersedes the incomplete SDK state above

After the earlier attempt recorded above, the environment progressed further:

- Android command-line tools 15859902 completed and matched SHA-256 `4e4c464f145a7512b57d088ac6c278c03c9eea610886b35a5e0804e74eedf583`.
- SDK Manager's actual platform package name was confirmed as `platforms;android-37.0`.
- Android Platform 37.0, Build Tools 36.0.0 and Platform Tools were installed successfully.
- The initial Java environment lacked `javac`; a full Temurin JDK 17.0.20.1 was then installed and `javac -version` succeeded.
- `./gradlew --no-daemon --stacktrace :bootstrap:assembleDebug` was run again and reached bootstrap Android resource-processing tasks before exiting with code 1.
- The temporary log `/tmp/jarvis-bootstrap-jdk.log` was not preserved across environments, so the final failure reason is still unknown and must be reproduced.
- No successful APK build is claimed.

The repository now uses `platforms;android-37.0` consistently and the local helper writes the next Gradle run to `build-logs/bootstrap-last.log` so the failure cannot be lost again.
