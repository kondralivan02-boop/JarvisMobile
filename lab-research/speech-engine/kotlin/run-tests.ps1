param([string]$Kotlinc = 'kotlinc', [string]$Java = 'java')
$ErrorActionPreference = 'Stop'
$testJar = Join-Path $PSScriptRoot 'speech-coordinator-tests.jar'
& $Kotlinc (Join-Path $PSScriptRoot 'src/SpeechCoordinator.kt') (Join-Path $PSScriptRoot 'tests/SpeechCoordinatorJvmTest.kt') -jvm-target 17 -include-runtime -d $testJar
if ($LASTEXITCODE -ne 0) { throw "Kotlin compilation failed: $LASTEXITCODE" }
& $Java -jar $testJar
if ($LASTEXITCODE -ne 0) { throw "JVM tests failed: $LASTEXITCODE" }
