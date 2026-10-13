plugins { id("com.android.application") version "9.4.1" }

android {
    namespace = "io.jarvis.cell.runtimegate"
    compileSdk = 37
    buildFeatures { buildConfig = true }
    defaultConfig {
        // Dedicated empty TEST host; never install over io.jarvis.mobile(.lab).
        applicationId = "io.jarvis.cell.runtimegate"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "0.1-cell-05.9"
        val sourceRef = System.getenv("CELL_GATE_BUILD_REF") ?: "unknown"
        require(sourceRef == "unknown" || Regex("[0-9a-f]{40}").matches(sourceRef))
        buildConfigField("String", "GATE_BUILD_REF", "\"$sourceRef\"")
        testInstrumentationRunner = "io.jarvis.cell.runtimegate.CellRuntimeInstrumentation"
    }
}

abstract class StagePinnedCell : Exec() {
    @get:org.gradle.api.tasks.OutputDirectory
    abstract val generatedDirectory: org.gradle.api.file.DirectoryProperty
}

val preparePinnedCell by tasks.registering(StagePinnedCell::class) {
    generatedDirectory.set(layout.buildDirectory.dir("generated/pinned"))
    inputs.file(project.file("prepare_sources.py"))
    commandLine("python3", project.file("prepare_sources.py").absolutePath)
}
androidComponents.onVariants { variant ->
    // Only this standalone test app; no source sets in production Jarvis change.
    variant.sources.kotlin?.addGeneratedSourceDirectory(
        preparePinnedCell, StagePinnedCell::generatedDirectory
    )
}
