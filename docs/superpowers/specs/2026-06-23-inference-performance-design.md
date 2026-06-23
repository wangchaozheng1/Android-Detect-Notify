# Inference Performance Design

## Goal

Raise the Android raw YOLO path toward the Ultralytics official APK baseline of
15-20 inference FPS on the same phone, while keeping the now-correct portrait
preview and overlay mapping stable.

## Current Evidence

The app currently reports about 4 FPS on device. The code also contains a hard
minimum inference interval of 120 ms, which caps throughput at about 8.3 FPS
before model runtime or preprocessing costs are considered. The camera frame
preprocess path still performs YUV to NV21, JPEG compression, JPEG decode,
bitmap rotation, bitmap scale, pixel extraction, and RGB float conversion.

## Approaches

1. Measure first, then optimize.
   Add per-frame timing for preprocess, ONNX Runtime execution, postprocess, and
   total latency. Remove the artificial 120 ms throttle so the measured runtime
   reflects the real bottleneck. This is the recommended first step because it
   preserves the current visual behavior and produces evidence for the next
   optimization.

2. Replace preprocessing immediately.
   Convert YUV directly to a 640x640 RGB NCHW tensor with letterbox math. This
   likely gives a large speedup, but it touches rotation, scaling, color, and
   coordinate assumptions at once.

3. Switch runtime format.
   Evaluate NCNN or TFLite export, matching Ultralytics mobile guidance. This
   can close the gap with official mobile demos, but it is a larger integration
   path than an ONNX Runtime tuning pass.

## Selected Design

Use approach 1 for this iteration. Add a small performance configuration object
that is unit-tested and visible to `MainActivity`. Add a timing model carried
with each prepared frame so logs can report preprocessing, inference, mapping,
postprocess, and total frame time. Set the minimum inference interval to `0 ms`;
the existing single in-flight guard remains the queue control.

The UI HUD remains compact. The detailed log line becomes the primary evidence
source for this iteration and will include fields that can be copied from the
app log or captured through logcat.

## Non-goals

- Do not replace the YUV/JPEG preprocessing path in this iteration.
- Do not introduce NCNN or TFLite in this iteration.
- Do not change model input size, confidence threshold, NMS behavior, or overlay
  mapping.

## Validation

- Unit tests must prove the performance config no longer caps inference below
  20 FPS and that timing totals are calculated from stage values.
- `:app:testDebugUnitTest` and `:app:assembleDebug` must pass.
- Emulator smoke evidence must show the app launches and log/HUD still update.
