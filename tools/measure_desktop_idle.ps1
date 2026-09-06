param(
    [Parameter(Mandatory = $true)][string]$Label,
    [string]$Executable = 'desktopApp/build/compose/binaries/main-release/app/Inami/Inami.exe',
    [int]$WarmupSeconds = 30,
    [int]$SampleSeconds = 60,
    [ValidateSet('Default', 'SOFTWARE_FAST', 'OPENGL', 'DIRECT3D')][string]$Renderer = 'Default'
)
$ErrorActionPreference = 'Stop'
Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class IdleCpuCycles {
    [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr window);
    [DllImport("user32.dll")] public static extern bool EnableWindow(IntPtr window, bool enable);
    [DllImport("user32.dll")] public static extern bool IsWindowEnabled(IntPtr window);
    [DllImport("kernel32.dll", SetLastError = true)] public static extern bool QueryProcessCycleTime(IntPtr process, out ulong cycles);
    [DllImport("kernel32.dll", SetLastError = true)] private static extern bool GetProcessTimes(IntPtr process, out long created, out long exited, out long kernel, out long user);
    public static double CpuSeconds(IntPtr process) {
        long created, exited, kernel, user;
        if (!GetProcessTimes(process, out created, out exited, out kernel, out user)) throw new System.ComponentModel.Win32Exception();
        return (kernel + user) / 10000000.0;
    }
}
'@
$workspace = Split-Path -Parent $PSScriptRoot
$image = (Resolve-Path -LiteralPath (Join-Path $workspace $Executable)).Path
$outputDirectory = Join-Path $workspace 'build/idle-benchmarks'
New-Item -ItemType Directory -Path $outputDirectory -Force | Out-Null
$runName = $Label + '-' + (Get-Date -Format 'yyyyMMdd-HHmmss')
$logPrefix = Join-Path $outputDirectory $runName
if (Get-CimInstance Win32_Process -Filter "Name = 'Inami.exe'" | Where-Object { $_.ExecutablePath -eq $image }) { throw 'Close existing instances of this build before measuring idle' }
$previousWindow = [IdleCpuCycles]::GetForegroundWindow()
$previousRenderer = $env:SKIKO_RENDER_API
$previousJavaOptions = $env:JAVA_TOOL_OPTIONS
try {
    $env:JAVA_TOOL_OPTIONS = ($previousJavaOptions + ' -Dinami.benchmark.idle=true').Trim()
    if ($Renderer -ne 'Default') { $env:SKIKO_RENDER_API = $Renderer }
    $app = Start-Process -FilePath $image -WorkingDirectory (Split-Path -Parent $image) -WindowStyle Hidden -RedirectStandardOutput ($logPrefix + '.stdout.log') -RedirectStandardError ($logPrefix + '.stderr.log') -PassThru
} finally {
    $env:SKIKO_RENDER_API = $previousRenderer
    $env:JAVA_TOOL_OPTIONS = $previousJavaOptions
}
Write-Output "Launched Inami PID=$($app.Id); warmup=${WarmupSeconds}s, sample=${SampleSeconds}s"
$launcher = $app
$rows = [System.Collections.Generic.List[object]]::new()
try {
    $startupDeadline = [DateTime]::UtcNow.AddSeconds(30)
    do {
        Start-Sleep -Milliseconds 200
        $child = Get-CimInstance Win32_Process -Filter "ParentProcessId = $($launcher.Id) AND Name = 'Inami.exe'" | Select-Object -First 1
    } while (!$child -and [DateTime]::UtcNow -lt $startupDeadline)
    if (!$child) { throw 'JVM child did not start' }
    $app = Get-Process -Id $child.ProcessId
    do {
        Start-Sleep -Milliseconds 100
        $app.Refresh()
    } while ($app.MainWindowHandle -eq 0 -and !$app.HasExited -and [DateTime]::UtcNow -lt $startupDeadline)
    if ($app.MainWindowHandle -eq 0) { throw 'JVM did not create a window' }
    # Keep the app visible and rendering, but prevent interaction during the idle sample.
    # Apply the same input isolation to baseline and candidate builds.
    [IdleCpuCycles]::EnableWindow($app.MainWindowHandle, $false) | Out-Null
    if ([IdleCpuCycles]::IsWindowEnabled($app.MainWindowHandle)) { throw 'Could not isolate benchmark input' }
    if ($previousWindow -ne [IntPtr]::Zero) {
        $focusRestored = [IdleCpuCycles]::SetForegroundWindow($previousWindow)
        Write-Output "Restored previous foreground window: $focusRestored"
    }
    Start-Sleep -Seconds $WarmupSeconds
    $app.Refresh()
    if (Select-String -LiteralPath ($logPrefix + '.stdout.log') -Pattern 'INAMI_BENCH_INPUT' -Quiet) {
        throw 'Discarded idle measurement: input occurred during startup'
    }
    if ($app.HasExited -or $app.WorkingSet64 -lt 20MB) { throw "JVM did not start; see $logPrefix.stderr.log" }
    Write-Output "Measuring JVM PID=$($app.Id), window=$($app.MainWindowHandle)"
    $startCpu = [IdleCpuCycles]::CpuSeconds($app.Handle)
    [UInt64]$startCycles = 0
    if (![IdleCpuCycles]::QueryProcessCycleTime($app.Handle, [ref]$startCycles)) { throw 'Cannot read CPU cycles' }
    $timer = [System.Diagnostics.Stopwatch]::StartNew()
    for ($sample = 0; $sample -lt $SampleSeconds; $sample++) {
        Start-Sleep -Seconds 1
        $app.Refresh()
        if ($app.HasExited) { throw 'App exited during idle measurement' }
        if (Select-String -LiteralPath ($logPrefix + '.stdout.log') -Pattern 'INAMI_BENCH_INPUT' -Quiet) {
            throw 'Discarded idle measurement: the app received mouse or keyboard input'
        }
        $rows.Add([pscustomobject]@{
            seconds = $timer.Elapsed.TotalSeconds
            cpuSeconds = [IdleCpuCycles]::CpuSeconds($app.Handle) - $startCpu
            workingSetMB = $app.WorkingSet64 / 1MB
            privateMB = $app.PrivateMemorySize64 / 1MB
            threads = $app.Threads.Count
            handles = $app.HandleCount
        })
    }
    $last = $rows[$rows.Count - 1]
    [UInt64]$endCycles = 0
    [IdleCpuCycles]::QueryProcessCycleTime($app.Handle, [ref]$endCycles) | Out-Null
    if (Select-String -LiteralPath ($logPrefix + '.stdout.log') -Pattern 'INAMI_BENCH_INPUT' -Quiet) {
        throw 'Discarded idle measurement: the app received mouse or keyboard input'
    }
    $summary = [pscustomobject]@{
        cpuCyclesPerSecond = ($endCycles - $startCycles) / $last.seconds
        label = $Label; pid = $app.Id; executable = $image
        renderer = $Renderer
        executableHash = (Get-FileHash -LiteralPath $image -Algorithm SHA256).Hash
        inputDisabled = $true
        applicationHashes = @(Get-ChildItem -LiteralPath (Join-Path (Split-Path -Parent $image) 'app') -File | Where-Object { $_.Name -like 'shared-*.jar' -or $_.Name -like 'desktopApp*.jar' -or $_.Extension -eq '.cfg' } | ForEach-Object { @{ name = $_.Name; sha256 = (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash } })
        warmupSeconds = $WarmupSeconds; sampleSeconds = $last.seconds
        cpuSeconds = $last.cpuSeconds
        cpuCorePercent = 100 * $last.cpuSeconds / $last.seconds
        cpuMachinePercent = 100 * $last.cpuSeconds / $last.seconds / [Environment]::ProcessorCount
        meanWorkingSetMB = ($rows | Measure-Object workingSetMB -Average).Average
        meanPrivateMB = ($rows | Measure-Object privateMB -Average).Average
        lastWorkingSetMB = $last.workingSetMB; lastPrivateMB = $last.privateMB
        threads = $last.threads; handles = $last.handles
    }
    $rows | Export-Csv -LiteralPath ($logPrefix + '.csv') -NoTypeInformation
    $summary | ConvertTo-Json | Set-Content -LiteralPath ($logPrefix + '.json')
    $summary | ConvertTo-Json
} finally {
    $app.Refresh()
    if (!$app.HasExited) {
        [IdleCpuCycles]::EnableWindow($app.MainWindowHandle, $true) | Out-Null
        $app.CloseMainWindow() | Out-Null
        if (!$app.WaitForExit(5000)) { $app.Kill() }
    }
}
