$ErrorActionPreference = "Stop"
$Port = 8765
$Adb = Get-Command adb -ErrorAction SilentlyContinue
if (-not $Adb) {
    throw "Install Android platform-tools and add adb.exe to PATH."
}

$Devices = & adb devices
if ($LASTEXITCODE -ne 0) { throw "ADB could not list USB devices." }
if (-not ($Devices -match "\sdevice$")) {
    throw "No authorized phone found. Connect it with a data cable, unlock it, enable USB debugging, and accept the computer prompt."
}

& adb reverse "tcp:$Port" "tcp:$Port"
if ($LASTEXITCODE -ne 0) { throw "Could not create the USB port bridge." }
Write-Host "USB bridge ready: phone 127.0.0.1:$Port -> this PC." -ForegroundColor Green
