# ML Kit test build

v0.17.0 uses the Google ML Kit generic object detector. No user-provided ONNX file is needed. ML Kit may require first-use model initialization/download. STREAM_MODE, multiple object detection (up to five), no classification. It does not identify game characters or teams. Center exclusion and size filtering are geometric heuristics only. The line indicates the nearest noncentral detected object, not a validated shot prediction. Real FPS depends on hardware. The older color/intercept implementation remains in repository history and is no longer used by the service.
