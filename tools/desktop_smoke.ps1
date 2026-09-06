param(
    [ValidateSet('Launch', 'Capture', 'Click', 'Key', 'Scroll', 'Stop')][string]$Action = 'Capture',
    [string]$Label = 'parity',
    [int]$X = 0, [int]$Y = 0,
    [string]$Keys = '',
    [int]$Wheel = -120,
    [switch]$Fixture
)
$ErrorActionPreference = 'Stop'
$workspace = Split-Path -Parent $PSScriptRoot
$statePath = Join-Path $workspace 'build/desktop-smoke.json'
$image = (Resolve-Path -LiteralPath (Join-Path $workspace 'desktopApp/build/compose/binaries/main-release/app/Inami/Inami.exe')).Path
$logs = Join-Path $workspace 'build/idle-benchmarks'
if ($Label -notmatch '^[a-zA-Z0-9_-]+$') { throw 'Invalid capture label' }
if ($Action -eq 'Launch') {
    if (Test-Path -LiteralPath $statePath) { throw 'Stop the previous smoke session first' }
    $previousOptions = $env:JAVA_TOOL_OPTIONS
    try {
        if ($Fixture) {
            $fixturePath = (Resolve-Path -LiteralPath (Join-Path $workspace 'build/desktop-parity-fixture')).Path
            $env:JAVA_TOOL_OPTIONS = '-Dinami.data.dir="' + $fixturePath + '" -Dinami.preferences.node=com/tanos/inami/parity-fixture'
        }
        $launcher = Start-Process -FilePath $image -WorkingDirectory (Split-Path -Parent $image) -WindowStyle Hidden -RedirectStandardOutput (Join-Path $logs "$Label.stdout.log") -RedirectStandardError (Join-Path $logs "$Label.stderr.log") -PassThru
    } finally { $env:JAVA_TOOL_OPTIONS = $previousOptions }
    Start-Sleep -Seconds 8
    $child = Get-CimInstance Win32_Process -Filter "ParentProcessId = $($launcher.Id) AND Name = 'Inami.exe'" | Select-Object -First 1
    if (!$child) { throw 'App JVM did not start' }
    $app = Get-Process -Id $child.ProcessId
    @{ pid = $app.Id; startTicks = $app.StartTime.Ticks; executable = $image } | ConvertTo-Json | Set-Content -LiteralPath $statePath
} else {
    $owned = Get-Content -LiteralPath $statePath -Raw | ConvertFrom-Json
    $app = Get-Process -Id $owned.pid
    if ($app.StartTime.Ticks -ne $owned.startTicks -or $app.Path -ne $owned.executable) { throw 'Smoke process identity changed' }
}
Add-Type -AssemblyName System.Windows.Forms
Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class InamiSmokeInput {
    [StructLayout(LayoutKind.Sequential)] public struct Rect { public int Left, Top, Right, Bottom; }
    [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
    [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out Rect rect);
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
    [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] public static extern bool SetPhysicalCursorPos(int x, int y);
    [DllImport("user32.dll")] public static extern void mouse_event(uint flags, uint dx, uint dy, int data, UIntPtr extra);
}
'@
[InamiSmokeInput]::SetProcessDPIAware() | Out-Null
switch ($Action) {
    'Click' {
        $rect = New-Object InamiSmokeInput+Rect
        [InamiSmokeInput]::GetWindowRect($app.MainWindowHandle, [ref]$rect) | Out-Null
        [InamiSmokeInput]::SetForegroundWindow($app.MainWindowHandle) | Out-Null
        if ([InamiSmokeInput]::GetForegroundWindow() -ne $app.MainWindowHandle) { throw 'Test app could not take focus; input was not sent' }
        [InamiSmokeInput]::SetPhysicalCursorPos($rect.Left + $X, $rect.Top + $Y) | Out-Null
        [InamiSmokeInput]::mouse_event(2, 0, 0, 0, [UIntPtr]::Zero)
        [InamiSmokeInput]::mouse_event(4, 0, 0, 0, [UIntPtr]::Zero)
        Start-Sleep -Milliseconds 300
    }
    'Key' {
        [InamiSmokeInput]::SetForegroundWindow($app.MainWindowHandle) | Out-Null
        if ([InamiSmokeInput]::GetForegroundWindow() -ne $app.MainWindowHandle) { throw 'Test app could not take focus; input was not sent' }
        [System.Windows.Forms.SendKeys]::SendWait($Keys)
        Start-Sleep -Milliseconds 300
    }
    'Scroll' {
        [InamiSmokeInput]::SetForegroundWindow($app.MainWindowHandle) | Out-Null
        if ([InamiSmokeInput]::GetForegroundWindow() -ne $app.MainWindowHandle) { throw 'Test app could not take focus; input was not sent' }
        $rect = New-Object InamiSmokeInput+Rect
        [InamiSmokeInput]::GetWindowRect($app.MainWindowHandle, [ref]$rect) | Out-Null
        [InamiSmokeInput]::SetPhysicalCursorPos($rect.Left + $X, $rect.Top + $Y) | Out-Null
        [InamiSmokeInput]::mouse_event(0x800, 0, 0, $Wheel, [UIntPtr]::Zero)
        Start-Sleep -Milliseconds 300
    }
    'Stop' {
        $app.CloseMainWindow() | Out-Null
        if (!$app.WaitForExit(5000)) { $app.Kill() }
        Remove-Item -LiteralPath $statePath
        Write-Output 'Closed owned smoke-test app'
        exit
    }
}
[InamiSmokeInput]::SetForegroundWindow($app.MainWindowHandle) | Out-Null
if ([InamiSmokeInput]::GetForegroundWindow() -ne $app.MainWindowHandle) { throw 'Test app could not take focus for capture' }
& (Join-Path $PSScriptRoot 'capture_desktop_window.ps1') -AppProcessId $app.Id -Output "build/idle-benchmarks/$Label.png" -Screen
Write-Output "Source-build JVM PID=$($app.Id)"
