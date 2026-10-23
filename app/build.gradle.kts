plugins {
    id("com.android.application")
}

fun envOrProperty(name: String): String =
    (project.findProperty(name)?.toString() ?: System.getenv(name) ?: "").trim()

val ownerDeviceSha256 = envOrProperty("JARVIS_OWNER_DEVICE_SHA256")
val ownerAccountSha256 = envOrProperty("JARVIS_OWNER_ACCOUNT_SHA256")
val labTaskFlowFlag = envOrProperty("JARVIS_LAB_TASK_FLOW_ENABLED")
val labLocalBrainFlag = envOrProperty("JARVIS_LAB_LOCAL_BRAIN_SHADOW_ENABLED")
val labCognitiveFlag = envOrProperty("JARVIS_LAB_COGNITIVE_RUNTIME_ENABLED")
require(labCognitiveFlag in listOf("", "true", "false"))
val sha256Hex = Regex("^[0-9a-fA-F]{64}$")
val gitSha = Regex("^[0-9a-fA-F]{40}$")
val allowDirtyBuild = envOrProperty("JARVIS_ALLOW_DIRTY_BUILD") == "true"
val requireBuildRefHead = envOrProperty("JARVIS_REQUIRE_BUILD_REF_HEAD") != "false"

fun gitOutput(vararg args: String): String =
    try {
        val pb = ProcessBuilder(listOf("git") + args.toList())
            .directory(rootProject.projectDir)
            .redirectErrorStream(true)
            .start()
        val out = pb.inputStream.bufferedReader().readText().trim()
        if (pb.waitFor() == 0) out else ""
    } catch (_: Exception) {
        ""
    }

val gitHead = gitOutput("rev-parse", "HEAD").lowercase()
val gitDirty = gitOutput("status", "--porcelain").isNotEmpty()
val explicitBuildRef = envOrProperty("JARVIS_BUILD_REF").lowercase()

// Final APK builds must pass JARVIS_BUILD_REF=<git rev-parse HEAD> on a clean tree.
// Dirty trees are refused unless JARVIS_ALLOW_DIRTY_BUILD=true (then ref is marked -dirty).
val buildRef = when {
    explicitBuildRef.isBlank() -> "unknown"
    !gitSha.matches(explicitBuildRef.removeSuffix("-dirty")) && !gitSha.matches(explicitBuildRef) ->
        error("JARVIS_BUILD_REF must be a 40-character git SHA when provided")
    gitDirty && !allowDirtyBuild ->
        error(
            "DIRTY_TREE_BUILD_REFUSED: working tree is dirty; commit first or set " +
                "JARVIS_ALLOW_DIRTY_BUILD=true (marks buildRef as <sha>-dirty)"
        )
    gitDirty && allowDirtyBuild -> {
        val base = explicitBuildRef.removeSuffix("-dirty")
        require(gitSha.matches(base)) { "bad dirty buildRef base" }
        if (requireBuildRefHead && gitHead.isNotBlank() && base != gitHead) {
            error("JARVIS_BUILD_REF=$base does not match HEAD=$gitHead")
        }
        "$base-dirty"
    }
    else -> {
        require(gitSha.matches(explicitBuildRef)) { "JARVIS_BUILD_REF must be 40-char SHA" }
        if (requireBuildRefHead && gitHead.isNotBlank() && explicitBuildRef != gitHead) {
            error("JARVIS_BUILD_REF=$explicitBuildRef does not match HEAD=$gitHead")
        }
        explicitBuildRef
    }
}

require(labLocalBrainFlag.isBlank() || labLocalBrainFlag == "true" || labLocalBrainFlag == "false") {
    "JARVIS_LAB_LOCAL_BRAIN_SHADOW_ENABLED must be true or false"
}
require(labTaskFlowFlag.isBlank() || labTaskFlowFlag == "true" || labTaskFlowFlag == "false") {
    "JARVIS_LAB_TASK_FLOW_ENABLED must be true or false when supplied"
}

require(
    (ownerDeviceSha256.isBlank() && ownerAccountSha256.isBlank()) ||
        (sha256Hex.matches(ownerDeviceSha256) && sha256Hex.matches(ownerAccountSha256))
) {
    "Owner binding must provide either no hashes (enrollment) or both 64-character SHA-256 hex hashes"
}
require(
    buildRef == "unknown" || gitSha.matches(buildRef) ||
        (buildRef.endsWith("-dirty") && gitSha.matches(buildRef.removeSuffix("-dirty")))
) {
    "JARVIS_BUILD_REF must be a 40-character git SHA (optional -dirty suffix)"
}
android {
    namespace = "io.jarvis.mobile"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.jarvis.mobile"
        minSdk = 26
        targetSdk = 37
        versionCode = 7
        versionName = "0.7.0-dev"
        // Experimental coordination never affects ordinary stable variants.
        buildConfigField("boolean", "TASK_FLOW_ENABLED", "false")
        buildConfigField("boolean", "LOCAL_BRAIN_SHADOW_ENABLED", "false")
        buildConfigField("boolean", "COGNITIVE_RUNTIME_ENABLED", "false")
        // Standalone cognitive diagnostic APK only. Lab/stable stay false.
        buildConfigField("boolean", "COGNITIVE_DIAGNOSTICS_STANDALONE", "false")

        buildConfigField(
            "String",
            "OWNER_DEVICE_SHA256",
            "\"${ownerDeviceSha256.lowercase()}\""
        )
        buildConfigField(
            "String",
            "OWNER_ACCOUNT_SHA256",
            "\"${ownerAccountSha256.lowercase()}\""
        )
        buildConfigField(
            "String",
            "BUILD_REF",
            "\"${buildRef.lowercase()}\""
        )
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        // Independently installed test app. The stable debug/release variants are unchanged.
        create("lab") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".lab"
            versionNameSuffix = "-lab"
            // Explicit owner-controlled test builds only. Defaults OFF.
            buildConfigField("boolean", "TASK_FLOW_ENABLED", (labTaskFlowFlag == "true").toString())
            buildConfigField("boolean", "LOCAL_BRAIN_SHADOW_ENABLED", (labLocalBrainFlag == "true").toString())
            buildConfigField("boolean", "COGNITIVE_RUNTIME_ENABLED", (labCognitiveFlag == "true").toString())
            matchingFallbacks += listOf("debug")
            // This experimental Lab targets the ARM64 Galaxy A52. Other variants
            // retain their ABI configuration; omit unused speech runtime binaries.
            ndk { abiFilters += "arm64-v8a" }
            // Lab is not bound to a phone or cloud account. Stable variants unchanged.
            buildConfigField("String", "OWNER_DEVICE_SHA256", "\"\"")
            buildConfigField("String", "OWNER_ACCOUNT_SHA256", "\"\"")
        }

        // Side-by-side cognitive diagnostic APK. Separate applicationId so it
        // installs next to io.jarvis.mobile.lab without updating or wiping Lab.
        // Does not alter the lab/debug/release buildType blocks above.
        create("diagnosticsLab") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".diagnostics.lab"
            // Bump only diagnostics packaging identity (Lab defaultConfig stays 7).
            versionNameSuffix = "-diagnostics-lab-e2.1"
            matchingFallbacks += listOf("debug")
            ndk { abiFilters += "arm64-v8a" }
            buildConfigField("boolean", "TASK_FLOW_ENABLED", "false")
            buildConfigField("boolean", "LOCAL_BRAIN_SHADOW_ENABLED", "false")
            buildConfigField("boolean", "COGNITIVE_DIAGNOSTICS_STANDALONE", "true")
            buildConfigField("String", "OWNER_DEVICE_SHA256", "\"\"")
            buildConfigField("String", "OWNER_ACCOUNT_SHA256", "\"\"")
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
}

// Local speech runtime and licensed model assets belong exclusively to Lab.
androidComponents.onVariants(androidComponents.selector().withBuildType("lab")) { variant ->
    // Lab experiment update only; stable and diagnostics packaging are untouched.
    variant.outputs.forEach { it.versionCode.set(13) }
}

val prepareHearingModels by tasks.registering(Exec::class) {
    workingDir(rootProject.projectDir)
    // The portable Windows builder passes its verified interpreter explicitly.
    // Regular Unix/CI builds retain the python3 fallback.
    val pythonCommand = providers.environmentVariable("JARVIS_BUILD_PYTHON").orElse("python3")
    commandLine(pythonCommand.get(), "scripts/prepare_hearing_models.py")
}
android.sourceSets.getByName("lab").assets.srcDir(rootProject.file(".local/hearing/assets"))
// One implementation, compiled only into Lab. No Activity/service opts in yet.
android.sourceSets.getByName("lab").kotlin.srcDir(rootProject.file("lab-research/speech-engine/kotlin/src"))

// Lab Kotlin is reused via symlinks under src/diagnosticsLab/java/io/jarvis/...
// (not copied). Manifest/res stay diagnostics-only and strip services/permissions.
// Hearing/CELL deps mirror Lab so those shared sources compile; the diagnostic
// launcher never starts those services.

val diagnosticsLabApplicationId = "io.jarvis.mobile.diagnostics.lab"

dependencies {
    add("labImplementation", project(":cell-contract"))
    add("labImplementation", files(rootProject.file(".local/hearing/sherpa.aar")).builtBy(prepareHearingModels))
    add("diagnosticsLabImplementation", project(":cell-contract"))
    add(
        "diagnosticsLabImplementation",
        files(rootProject.file(".local/hearing/sherpa.aar")).builtBy(prepareHearingModels)
    )
}
tasks.matching { it.name == "preLabBuild" }.configureEach { dependsOn(prepareHearingModels) }
tasks.matching { it.name == "preDiagnosticsLabBuild" }.configureEach { dependsOn(prepareHearingModels) }

// Fail closed: diagnostic assemble must never ship as io.jarvis.mobile.lab.
tasks.register("assertDiagnosticsLabApplicationId") {
    group = "verification"
    description = "Require diagnosticsLab APK applicationId == $diagnosticsLabApplicationId"
    doLast {
        val apk = layout.projectDirectory.file("build/outputs/apk/diagnosticsLab/app-diagnosticsLab.apk").asFile
        require(apk.isFile) { "Missing diagnosticsLab APK at ${apk.path}" }
        val analyzer = fileTree(System.getenv("ANDROID_SDK_ROOT") ?: System.getenv("ANDROID_HOME") ?: "/opt/android-sdk") {
            include("**/apkanalyzer")
        }.files.minByOrNull { it.path } ?: error("apkanalyzer not found")
        val proc = ProcessBuilder(analyzer.absolutePath, "manifest", "application-id", apk.absolutePath)
            .redirectErrorStream(true)
            .start()
        val out = proc.inputStream.bufferedReader().readText().trim()
        val code = proc.waitFor()
        require(code == 0) { "apkanalyzer failed ($code): $out" }
        require(out == diagnosticsLabApplicationId) {
            "DIAGNOSTICS_APPLICATION_ID_GUARD: expected $diagnosticsLabApplicationId but got $out"
        }
        val vcProc = ProcessBuilder(analyzer.absolutePath, "manifest", "version-code", apk.absolutePath)
            .redirectErrorStream(true)
            .start()
        val vcOut = vcProc.inputStream.bufferedReader().readText().trim()
        require(vcProc.waitFor() == 0) { "apkanalyzer version-code failed: $vcOut" }
        val versionCode = vcOut.toIntOrNull() ?: error("bad versionCode: $vcOut")
        require(versionCode >= 12) {
            "DIAGNOSTICS_VERSION_CODE_GUARD: expected >=12 but got $versionCode"
        }
        logger.lifecycle("DIAGNOSTICS_APPLICATION_ID_GUARD_PASS id=$out versionCode=$versionCode")
    }
}
tasks.matching { it.name == "assembleDiagnosticsLab" }.configureEach {
    finalizedBy("assertDiagnosticsLabApplicationId")
}

// Lab updates independently at versionCode 8; stable stays at 7; diagnostics stays at 12.
extensions.configure<com.android.build.api.variant.ApplicationAndroidComponentsExtension>("androidComponents") {
    onVariants(selector().withBuildType("lab")) { variant ->
        variant.outputs.forEach { output ->
            output.versionCode.set(8)
        }
    }
    onVariants(selector().withBuildType("diagnosticsLab")) { variant ->
        variant.outputs.forEach { output ->
            output.versionCode.set(12)
        }
    }
}
