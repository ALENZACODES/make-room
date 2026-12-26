# Sets each of the eight capture frames through the debug hook, waits, and saves a screenshot.
param([string]$OutDir = ".")
$adb = Join-Path $PSScriptRoot "platform-tools\adb.exe"
if (-not (Test-Path $adb)) { $adb = ".\platform-tools\adb.exe" }
$frames = @("01","02","03","04","05","06","07","08")
foreach ($f in $frames) {
    & $adb shell am broadcast -a dev.johnk.makeroom.FRAME -n dev.johnk.makeroom/.app.CaptureFrameReceiver --es frame $f | Out-Null
    Start-Sleep -Seconds 4
    & $adb shell screencap -p /sdcard/r37.png | Out-Null
    & $adb pull /sdcard/r37.png (Join-Path $OutDir ("r37-" + $f + ".png")) | Out-Null
    & $adb shell uiautomator dump /sdcard/ui.xml | Out-Null
    & $adb pull /sdcard/ui.xml (Join-Path $OutDir ("r37-" + $f + ".xml")) | Out-Null
    $line = (py hb28-ui.py (Join-Path $OutDir ("r37-" + $f + ".xml")) | Select-Object -Skip 1 -First 5) -join " | "
    Write-Output ("FRAME " + $f + " " + $line)
}
