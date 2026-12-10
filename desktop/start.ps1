$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$VenvPython = Join-Path $Root ".venv\Scripts\python.exe"
$Port = 8765

if (-not (Test-Path -LiteralPath $VenvPython)) {
    $PythonLauncher = Get-Command py -ErrorAction SilentlyContinue
    if (-not $PythonLauncher) {
        throw "Install Python 3.12 from https://www.python.org/downloads/ and run this script again."
    }
    & py -3.12 -m venv (Join-Path $Root ".venv")
    if ($LASTEXITCODE -ne 0) { throw "Could not create the Python environment." }
}

$TorchIndex = $env:BRAWLPRACTICE_TORCH_INDEX_URL
if (-not $TorchIndex) { $TorchIndex = "https://download.pytorch.org/whl/cu132" }
$CudaReady = & $VenvPython -c "import torch; print(torch.cuda.is_available())" 2>$null
if ($LASTEXITCODE -ne 0 -or $CudaReady -ne "True") {
    & $VenvPython -m pip install --upgrade pip
    if ($LASTEXITCODE -ne 0) { throw "Could not update pip." }
    & $VenvPython -m pip install --upgrade torch torchvision --index-url $TorchIndex
    if ($LASTEXITCODE -ne 0) {
        throw "Could not install the GPU runtime. Set BRAWLPRACTICE_TORCH_INDEX_URL to the CUDA wheel index for this PC and rerun."
    }
}
$PackagesReady = & $VenvPython -c "import cv2, ultralytics; print('ready')" 2>$null
if ($LASTEXITCODE -ne 0) {
    & $VenvPython -m pip install -r (Join-Path $Root "requirements.txt")
    if ($LASTEXITCODE -ne 0) { throw "Could not install the BrawlPractice AI packages." }
}

$Gpu = & $VenvPython -c "import torch; print(torch.cuda.get_device_name(0) if torch.cuda.is_available() else 'NO_GPU')"
if ($LASTEXITCODE -ne 0 -or $Gpu -eq "NO_GPU") {
    throw "PyTorch cannot see an NVIDIA GPU. See https://pytorch.org/get-started/locally/ and set BRAWLPRACTICE_TORCH_INDEX_URL for the matching CUDA wheel."
}
Write-Host "GPU: $Gpu" -ForegroundColor Green

$Adb = Get-Command adb -ErrorAction SilentlyContinue
if ($Adb) {
    & adb reverse "tcp:$Port" "tcp:$Port"
    if ($LASTEXITCODE -ne 0) {
        Write-Warning "USB bridge not ready. Connect an unlocked phone, enable USB debugging, accept the prompt, then run desktop\connect-phone.ps1."
    }
} else {
    Write-Warning "Android platform-tools are not on PATH. Install ADB, connect the phone, then run desktop\connect-phone.ps1."
}

$env:BRAWLPRACTICE_OPEN_BROWSER = "1"
Set-Location $Root
& $VenvPython (Join-Path $Root "server.py")
