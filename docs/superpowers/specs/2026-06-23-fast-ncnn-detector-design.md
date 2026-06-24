# Fast NCNN Detector Design

Status: implemented through first NCNN CPU runtime smoke on 2026-06-24.

## Goal

Build a fast Android detector variant from the current raw YOLO ONNX app, aiming
to approach the user-observed Ultralytics official APK baseline of 15-20
inference FPS on the same phone and model family.

## Model Format Direction

For general Android phones, the fastest practical route is not plain ONNX
Runtime CPU. The preferred first fast route is NCNN with Android native code,
FP16-friendly inference, and optional Vulkan GPU acceleration. TFLite/LiteRT
with GPU or NNAPI is another strong route, but NCNN maps more directly to
Ultralytics mobile export guidance and YOLO deployment examples.

Vendor NPU SDKs can be faster, but they are not a first version target because
they are device-specific.

## Selected First Version

Build the fast app in two phases.

Phase A is based on the current ONNX asset and should be implemented first:
add an ONNX Fast backend that tries ONNX Runtime NNAPI or XNNPACK execution
providers before falling back to the existing CPU path. This gives a buildable
fast variant without waiting for model conversion or an Android native toolchain.

Phase B adds an NCNN detector backend while preserving the ONNX backend as the
fallback and comparison path.

The first version should:

- keep the existing portrait Camera2 preview and overlay UI;
- keep the existing class metadata/fallback class list behavior where possible;
- add a detector backend mode so details/logs show whether the active path is
  ONNX CPU, ONNX NNAPI, ONNX XNNPACK, or NCNN;
- try ONNX NNAPI/XNNPACK from the current `yolov8n.onnx` before adding NCNN;
- load NCNN model assets from `android/app/src/main/assets/ncnn/` in Phase B;
- expose the active backend in logs and the details panel;
- keep app-side YOLO postprocessing and coordinate mapping unless NCNN output
  requires a small adapter;
- collect stage timing for preprocessing, native inference, postprocessing, and
  total time.

## ONNX Fast Backend

Expected ONNX Runtime provider order:

1. NNAPI, when Android API level and model support allow it.
2. XNNPACK, when NNAPI cannot be used or fails to initialize.
3. CPU fallback with the current optimized session options.

The selected backend and fallback reason must be visible in logs and the details
panel.

## NCNN Assets

Expected NCNN assets:

```text
android/app/src/main/assets/ncnn/yolov8n.ncnn.param
android/app/src/main/assets/ncnn/yolov8n.ncnn.bin
android/app/src/main/assets/ncnn/metadata.txt
```

`metadata.txt` is a small app-owned file with values needed by the Kotlin/JNI
bridge, for example:

```text
input_size=640
class_count=80
input_name=in0
output_name=out0
```

If conversion tooling is unavailable on the development machine, the app should
still compile with an NCNN backend stub that reports a clear unavailable status
and falls back to ONNX Runtime.

## Native Integration

Use a small JNI layer:

```text
NcnnDetectorBridge.kt
native-lib.cpp
```

Kotlin owns camera, preprocessing, class names, and overlay mapping. Native code
owns NCNN network load and inference. The JNI boundary should pass a
`FloatArray` in RGB NCHW 640x640 format for the first version. This is not the
final fastest preprocessing path, but it isolates runtime speed first. A later
iteration can move YUV resize/color conversion into native code.

## Backend Selection

Default selection should be:

1. Use NCNN if native library loads and NCNN model assets are present.
2. Fall back to ONNX Runtime otherwise.

Logs must include the fallback reason, such as missing native library, missing
NCNN assets, or model load failure.

## Validation Targets

P0 for first version:

- Debug APK builds.
- Unit tests pass.
- App starts on emulator with NCNN assets/runtime available.
- App logs active backend as `NCNN CPU`.
- Existing ONNX detection path remains as fallback when NCNN initialization
  fails.

2026-06-24 emulator smoke result:

- `sdk_gphone16k_x86_64` installed and launched the debug APK.
- NCNN model loaded from assets with input `in0`, output `out0`, threads `2`.
- Camera streams started and frame logs reported objects, preprocessing,
  inference, postprocess, total time, preview FPS, inference FPS, dropped frames,
  and overlay count.
- x86_64 emulator performance was low (`0.2-0.3` inference FPS in the captured
  sample) and is not considered representative of the ARM64 phone target.

P1 for phone validation after NCNN assets are present:

- 60-second average inference FPS >= 10 on the user's phone.
- Target stretch goal: 15-20 FPS on the user's phone.
- Stage logs show whether the remaining bottleneck is preprocessing, native
  inference, or postprocessing.

## Non-goals

- Do not remove ONNX Runtime in the first version.
- Do not require vendor-specific NPU SDKs.
- Do not rewrite the camera pipeline or overlay mapping in this iteration.
- Do not move YUV preprocessing into native code until the NCNN runtime path is
  proven to load and run.
