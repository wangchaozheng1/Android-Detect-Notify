# Performance Optimization Spec

Status: draft, created 2026-06-23. Updated 2026-06-24 for NCNN runtime work.

## Goal

Bring the default `yolov8n.onnx` real-time inference path closer to the
Ultralytics official Android APK baseline observed by the user: 15-20 inference
FPS on the same model and same phone.

## Current Baseline

- Device observation before this spec: about 4 inference FPS.
- Previous app code had `MIN_INFERENCE_INTERVAL_MS = 120`, which capped accepted
  inference frames to at most about 8.3 FPS.
- Current preprocessing path still uses camera `YUV_420_888` -> NV21 -> JPEG
  encode -> JPEG decode -> bitmap rotate/scale -> pixel copy -> RGB NCHW float.
- Current ONNX Runtime session uses CPU execution with graph optimization level
  `ALL_OPT` and tested `INTRA_OP_THREADS = 2`.

## Iteration 1 Scope

- Remove the artificial minimum inference interval by setting it to `0 ms`.
- Keep the single in-flight inference guard so frames are dropped instead of
  queued.
- Add stage timing to frame logs:
  - `preprocess`
  - `inference`
  - `postprocess`
  - `total`
- Keep portrait preview, overlay mapping, model input size, confidence threshold,
  and NMS threshold unchanged.

## Iteration 2 Scope

- Replace the ONNX output flatten path that used `ArrayList<Float>` boxing with a
  preallocated `FloatArray` flattener.
- Keep output shape inference and value order unchanged.
- Continue reporting the same `postprocess` timing field so the impact is visible
  in emulator or device logs.

## Non-goals For Iteration 1

- Do not replace the YUV/JPEG preprocessing chain yet.
- Do not introduce NCNN, TFLite, GPU, or NNAPI runtime changes yet.
- Do not change model export format.

## Next Candidate Optimizations

1. Benchmark the new NCNN CPU backend on the user's ARM64 phone. The emulator
   smoke test proves that NCNN loads and runs, but x86_64 emulator timings are
   not representative of phone performance.
2. Replace JPEG-based preprocessing with direct YUV to 640x640 RGB NCHW tensor
   conversion.
3. Benchmark `INTRA_OP_THREADS` values `1`, `2`, and `4` for both NCNN CPU and
   ONNX fallback on phone.
4. If NCNN CPU remains below target, evaluate NCNN Vulkan or TFLite/LiteRT GPU
   with the same `yolov8n` model family.

## Iteration 3 NCNN Runtime

- `yolov8n.onnx` was converted to NCNN with `pnnx`, input shape
  `[1,3,640,640]f32`, and `fp16=1`.
- NCNN assets live under `android/app/src/main/assets/ncnn/`:
  - `yolov8n.ncnn.param`
  - `yolov8n.ncnn.bin`
  - `metadata.txt`
- Android native libraries are packaged for:
  - `arm64-v8a` for phone testing
  - `x86_64` for emulator smoke testing
- The app now tries NCNN first. If NCNN native libraries or assets fail to load,
  it falls back to the ONNX Runtime fast session path.
- When NCNN loads successfully, the app does not create an ONNX Runtime session
  at startup. This avoids an observed x86_64 emulator crash in ORT session
  creation while keeping ONNX as a fallback path when NCNN is unavailable.
- JNI currently accepts the existing RGB NCHW `FloatArray`; preprocessing is
  still Kotlin/Bitmap/JPEG based and remains a major expected bottleneck.

## 2026-06-24 Emulator Smoke Evidence

- Device: `sdk_gphone16k_x86_64`, ABI `x86_64`.
- Build command: `.\gradlew.bat --no-daemon :app:testDebugUnitTest :app:assembleDebug`.
- Result: build and unit tests passed; debug APK generated.
- APK size observed: `139321463` bytes.
- APK inspection confirmed packaged files:
  - `lib/arm64-v8a/libncnn.so`
  - `lib/arm64-v8a/libncnn_bridge.so`
  - `lib/x86_64/libncnn.so`
  - `lib/x86_64/libncnn_bridge.so`
  - `assets/ncnn/yolov8n.ncnn.param`
  - `assets/ncnn/yolov8n.ncnn.bin`
- Emulator install result: `adb install -r ... app-debug.apk` returned
  `Success`.
- Runtime log evidence:
  - `Loaded NCNN model param=ncnn/yolov8n.ncnn.param bin=ncnn/yolov8n.ncnn.bin input=in0 output=out0 threads=2`
  - `Detector backend: NCNN CPU`
  - `Camera preview and inference streams started`
  - `frame=1 objects=2 preprocess=525ms inference=800ms postprocess=597ms total=1923ms previewFps=26.6 inferenceFps=0.2 dropped=58 overlays=1`
  - `frame=2 objects=1 preprocess=697ms inference=1247ms postprocess=1275ms total=3219ms previewFps=25.8 inferenceFps=0.3 dropped=98 overlays=2`
- Interpretation: the x86_64 emulator verifies startup, camera, NCNN inference,
  postprocess, and overlay update plumbing. It is not a phone performance pass;
  ARM64 phone benchmarking is still required for the 15-20 FPS target.

## Evidence Requirements

Each performance run should collect:

- APK commit SHA.
- Device or emulator model.
- Model file name and SHA-256 prefix.
- 60 second copied app log or logcat sample containing stage timing lines.
- Mean and observed range for inference FPS and total frame time.
- Screenshot showing HUD after at least 10 seconds of runtime.
