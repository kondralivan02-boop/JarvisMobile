plugins { id("com.android.application") version "9.4.1" }
android {
    namespace = "io.jarvis.cell.adaptergate"
    compileSdk = 37
    buildFeatures { buildConfig = true }
    defaultConfig {
        applicationId = "io.jarvis.cell.adaptergate"
        minSdk = 26
        targetSdk = 37
        versionCode = 3
        versionName = "0.3-cell-06.5-ui"
        val ref = System.getenv("CELL_GATE_BUILD_REF") ?: "unknown"
        require(ref == "unknown" || Regex("[0-9a-f]{40}").matches(ref))
        buildConfigField("String", "GATE_BUILD_REF", "\"$ref\"")
    }
}
abstract class StageCell64 : Exec() {
    @get:org.gradle.api.tasks.OutputDirectory
    abstract val generatedDirectory: org.gradle.api.file.DirectoryProperty
}
val pinned by tasks.registering(StageCell64::class) {
    generatedDirectory.set(layout.buildDirectory.dir("generated/pinned"))
    inputs.file(project.file("prepare_sources.py"))
    commandLine("python3", project.file("prepare_sources.py").absolutePath)
}
androidComponents.onVariants { variant ->
    variant.sources.kotlin?.addGeneratedSourceDirectory(pinned, StageCell64::generatedDirectory)
}
