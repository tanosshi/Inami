param(
    [string]$Jdk = $env:JAVA_HOME,
    [string]$Fixture = 'build/desktop-parity-fixture/media/Playback fixture.wav'
)
$ErrorActionPreference = 'Stop'
$workspace = Split-Path -Parent $PSScriptRoot
if (!$Jdk) { $Jdk = Split-Path -Parent (Split-Path -Parent (Get-Command javac).Source) }
$image = Join-Path $workspace 'desktopApp/build/compose/binaries/main-release/app/Inami'
$classes = Join-Path $workspace 'build/packaged-audio-smoke'
New-Item -ItemType Directory -Path $classes -Force | Out-Null
$jars = Join-Path $image 'app/*'
& (Join-Path $Jdk 'bin/javac.exe') --release 21 -cp $jars -d $classes (Join-Path $PSScriptRoot 'fixture/PackagedAudioSmoke.java')
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& (Join-Path $Jdk 'bin/java.exe') -cp "$classes;$jars" PackagedAudioSmoke (Join-Path $workspace $Fixture) $classes
exit $LASTEXITCODE
