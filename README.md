# BrawlPractice 0.18.0

BrawlPractice processes saved Brawl Stars training recordings. The Android app sends a selected video to a connected PC over USB; AI inference and silhouette outlines run on the PC GPU. The phone only streams the original file and displays transfer status.

This is an experimental visual analysis tool. It does not automate input, read game memory, modify the game, or bypass anti-cheat. Use recordings and features only where the game permits them. The app does not capture a live screen.

## PC setup

Requirements: Windows, Python 3.12, an NVIDIA GPU with a working CUDA driver, Android platform-tools (ADB), and a USB data cable.

1. Connect and unlock the phone. Enable USB debugging and accept its computer authorization prompt.
2. Run desktop/start.ps1 in PowerShell. On first launch it creates a Python environment, installs a CUDA-enabled PyTorch runtime and the desktop packages, creates the USB port bridge, and opens the local dashboard.
3. If this PC needs a different PyTorch CUDA wheel, set BRAWLPRACTICE_TORCH_INDEX_URL to the wheel index selected for its hardware at [PyTorch Start Locally](https://pytorch.org/get-started/locally/), then rerun the script.
4. Keep the PC server window open. If the phone is connected later, run desktop/connect-phone.ps1.
5. In BrawlPractice on the phone, tap **Обрати тренувальний запис**, choose a saved video, and wait for GPU processing. The outlined result appears on the PC dashboard and is saved under desktop/results/.

The ADB bridge sends requests only through the USB connection to 127.0.0.1:8765; the server binds to the PC loopback interface. Video is streamed from the phone in 64 KB chunks and is not decoded or analyzed on the phone. The temporary upload is deleted after processing. The annotated MP4 is kept on the PC and has no audio track.

## Detection

The default desktop model is Ultralytics YOLOE instance segmentation with text prompts for Brawl Stars and cartoon game characters. Its masks are drawn as contours over every output frame. This zero-shot model is experimental: it may miss characters or outline false positives and does not identify individual Brawlers. A custom instance-segmentation checkpoint can be selected with the BRAWLPRACTICE_MODEL environment variable. You can change the text prompts with BRAWLPRACTICE_PROMPTS.

The first analysis downloads model weights and a text encoder to the PC. See the [YOLOE documentation](https://docs.ultralytics.com/models/yoloe) for supported prompts and setup details.

## Android APK

The Android APK is built by the **Android APK** GitHub Actions workflow. Pushes to main and brawlpractice/** upload a debug APK artifact. Branch builds do not publish Releases.

The app has one **Оновити застосунок** button. It checks the latest GitHub Release, downloads a newer APK, verifies its package, version, signature and optional SHA-256, then opens Android's installer. Android still requires the user to confirm installation.

To publish a signed update, configure the signing secrets listed in .github/workflows/android.yml and run the workflow with publish enabled. Install the first signed release manually. Later releases must use the same signing key; the updater rejects APKs signed with another key. Debug APKs are not an update channel.
