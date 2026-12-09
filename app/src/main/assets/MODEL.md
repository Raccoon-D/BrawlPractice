# Model-free test build

v0.12.0 runs without model weights. YoloDetector is an explicit empty-list mock; the app uses the color candidate detector instead. The color detector is heuristic, not AI, and its line is a direct visualization, not a validated prediction.

The actual ONNX implementation is preserved in Git history at commit 2a77829dfcedc8326f86d835f0a49d7e06dd8d8d. When a compatible trained model is available, restore the runtime dependency and implementation. The assets directory is retained and ONNX files are configured as uncompressed assets.

Use only in permitted game testing.
