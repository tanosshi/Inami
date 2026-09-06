param([string]$Executable = 'build/idle-fix-1-app/Inami.exe')
$ErrorActionPreference = 'Stop'
$workspace = Split-Path -Parent $PSScriptRoot
$image = (Resolve-Path -LiteralPath (Join-Path $workspace $Executable)).Path
$outputDirectory = Join-Path $workspace 'build/idle-benchmarks'
$oldOptions = $env:JAVA_TOOL_OPTIONS
try {
    $env:JAVA_TOOL_OPTIONS = '-XX:NativeMemoryTracking=summary'
    $launcher = Start-Process -FilePath $image -WorkingDirectory (Split-Path -Parent $image) -WindowStyle Hidden -RedirectStandardOutput (Join-Path $outputDirectory 'profile.stdout.log') -RedirectStandardError (Join-Path $outputDirectory 'profile.stderr.log') -PassThru
} finally { $env:JAVA_TOOL_OPTIONS = $oldOptions }
Write-Output "Profiling source build; launcher PID=$($launcher.Id)"
Start-Sleep -Seconds 30
$child = Get-CimInstance Win32_Process -Filter "ParentProcessId = $($launcher.Id) AND Name = 'Inami.exe'" | Select-Object -First 1
if (!$child) { throw 'JVM child not found' }
$app = Get-Process -Id $child.ProcessId
try {
    $jcmd = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.7.6-hotspot\bin\jcmd.exe'
    & $jcmd $app.Id VM.native_memory summary | Set-Content -LiteralPath (Join-Path $outputDirectory 'profile-native-memory.txt')
    & $jcmd $app.Id GC.heap_info | Set-Content -LiteralPath (Join-Path $outputDirectory 'profile-heap.txt')
    & (Join-Path $PSScriptRoot 'capture_desktop_window.ps1') -AppProcessId $app.Id -Output 'build/idle-benchmarks/profile-window.png'
    $app.Refresh()
    $app | Select-Object Id, CPU, WorkingSet64, PrivateMemorySize64
} finally {
    if (!$app.HasExited) {
        $app.CloseMainWindow() | Out-Null
        if (!$app.WaitForExit(5000)) { $app.Kill() }
    }
}
