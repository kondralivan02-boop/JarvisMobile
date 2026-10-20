param([string]$Kotlinc = 'kotlinc', [string]$Java = 'java')
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
$src = Join-Path $root 'app/src/main/java/io/jarvis/mobile/hearing'
$testJar = Join-Path $PSScriptRoot 'hearing-release-probe.jar'
$sources = @('PcmRing.kt', 'PcmCapture.kt', 'EnergySegments.kt', 'NeuralSpeechSegments.kt', 'HearingEngine.kt') | ForEach-Object { Join-Path $src $_ }
$sources += Join-Path $PSScriptRoot 'tests/HearingReleaseProbe.kt'
& $Kotlinc @sources -jvm-target 1.8 -include-runtime -d $testJar
if ($LASTEXITCODE -ne 0) { throw "Hearing probe compilation failed: $LASTEXITCODE" }
foreach ($scenario in @('normal', 'close', 'early')) {
  & $Java -jar $testJar $scenario
  if ($LASTEXITCODE -ne 0) { throw "Hearing probe $scenario failed: $LASTEXITCODE" }
}
