plugins { id("com.android.application") version "9.4.1" }

android {
    namespace = "io.jarvis.cell07.storagegate"
    compileSdk = 37
    buildFeatures { buildConfig = true }
    defaultConfig {
        // Dedicated empty TEST host; never install over io.jarvis.mobile(.lab).
        applicationId = "io.jarvis.cell07.storagegate"
        minSdk = 26
        targetSdk = 37
        versionCode = 3
        versionName = "0.3-cell-07.2-manual"
        val sourceRef = System.getenv("CELL_GATE_BUILD_REF") ?: "unknown"
        require(sourceRef == "unknown" || Regex("[0-9a-f]{40}").matches(sourceRef))
        buildConfigField("String", "GATE_BUILD_REF", "\"$sourceRef\"")
        testInstrumentationRunner = "io.jarvis.cell07.storagegate.StorageInstrumentation"
    }
}

abstract class StagePinnedCell : Exec() {
    @get:org.gradle.api.tasks.OutputDirectory
    abstract val generatedDirectory: org.gradle.api.file.DirectoryProperty
}

val preparePinnedCell by tasks.registering(StagePinnedCell::class) {
    generatedDirectory.set(layout.buildDirectory.dir("generated/pinned"))
    inputs.file(project.file("prepare_sources.py"))
    inputs.dir(project.file("../cell-07-memory-contract/src/main/kotlin"))
    inputs.file(project.file("../android-adapter-gate/src/main/java/io/jarvis/cell/adaptergate/InterruptedWriteProbe.kt"))
    commandLine("python3", project.file("prepare_sources.py").absolutePath)
}
androidComponents.onVariants { variant ->
    // Only this standalone test app; no source sets in production Jarvis change.
    variant.sources.kotlin?.addGeneratedSourceDirectory(
        preparePinnedCell, StagePinnedCell::generatedDirectory
    )
}
