# Desktop AI

Frame recognition runs on the PC GPU. The Android app streams a user-selected training video over a USB ADB reverse connection and does not run a detector or decode video frames.

The desktop tool uses a YOLOE instance-segmentation checkpoint with text prompts by default. Predictions are experimental and may miss characters or include false positives. A custom segmentation checkpoint can be selected with the BRAWLPRACTICE_MODEL environment variable. Model weights and source recordings are kept on the PC and are not committed to this repository.
