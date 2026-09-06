param([Parameter(Mandatory = $true)][int]$AppProcessId, [string]$Output = 'build/idle-benchmarks/window.png', [switch]$Screen)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class DesktopWindowCapture {
    [StructLayout(LayoutKind.Sequential)] public struct RECT { public int Left, Top, Right, Bottom; }
    [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);
    [DllImport("user32.dll")] public static extern bool PrintWindow(IntPtr h, IntPtr dc, uint flags);
    [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
}
'@
[DesktopWindowCapture]::SetProcessDPIAware() | Out-Null
$app = Get-Process -Id $AppProcessId
$rect = New-Object DesktopWindowCapture+RECT
if ($app.MainWindowHandle -eq 0 -or ![DesktopWindowCapture]::GetWindowRect($app.MainWindowHandle, [ref]$rect)) { throw 'App has no window' }
$bitmap = New-Object System.Drawing.Bitmap(($rect.Right - $rect.Left), ($rect.Bottom - $rect.Top))
$graphics = [System.Drawing.Graphics]::FromImage($bitmap)
if ($Screen) {
    $graphics.CopyFromScreen($rect.Left, $rect.Top, 0, 0, $bitmap.Size)
} else {
    $dc = $graphics.GetHdc()
    try { [DesktopWindowCapture]::PrintWindow($app.MainWindowHandle, $dc, 2) | Out-Null }
    finally { $graphics.ReleaseHdc($dc) }
}
$bitmap.Save((Join-Path (Split-Path -Parent $PSScriptRoot) $Output), [System.Drawing.Imaging.ImageFormat]::Png)
$graphics.Dispose()
$bitmap.Dispose()
Write-Output "$($rect.Left),$($rect.Top),$($rect.Right),$($rect.Bottom)"
