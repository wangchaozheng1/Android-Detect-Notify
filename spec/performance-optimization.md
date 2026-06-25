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

## Iteration 4 Lower Inference Capture Stream

- User phone evidence after NCNN CPU integration showed about `8.5` inference
  FPS with `preview=1920x1080` and `inference=1280x720`.
- Stage timings from the phone were typically:
  - `preprocess`: about `20-41ms`, often around `30ms`
  - `inference`: about `51-72ms`, often around `60ms`
  - `postprocess`: about `4-10ms`
  - `total`: about `90-110ms`
- Because the model input remains `640x640` and a 16:9 camera frame letterboxes
  to an effective `640x360` image area, the inference capture stream now targets
  `640x360` instead of `1280x720`.
- Preview remains `1920x1080` target quality. Only the ImageReader inference
  capture stream is reduced.
- Expected benefit: reduce YUV/JPEG/Bitmap preprocessing cost and camera stream
  bandwidth while preserving the same 16:9 geometry for overlay mapping.
- Required phone validation:
  - Details/log line should show `Opening camera ... preview=1920x1080 inference=640x360` or nearest device-supported 16:9 size not exceeding `640x360`.
  - Compare a 20-30 second copied log against the previous `8.5 FPS` baseline.
  - If `preprocess` does not drop meaningfully, the next optimization remains
    direct YUV to RGB NCHW conversion.

Phone evidence after this change showed:

- Actual selected stream was `inference=320x240`, not the requested `640x360`.
- `preprocess` improved to about `11-20ms`.
- `inference` remained about `55-72ms`.
- Overall inference FPS improved to about `10 FPS`.

This confirms capture stream reduction helps preprocessing. The next experiment
is NCNN thread tuning.

## Iteration 5 NCNN Thread Tuning And Size Diagnostics

- NCNN now uses `RealtimePerformanceConfig.NCNN_THREADS = 4`.
- ONNX Runtime fallback remains on `INTRA_OP_THREADS = 2`.
- Startup logs now include `Supported inference YUV sizes: ...` before selecting
  the ImageReader stream. This is needed because the phone selected `320x240`,
  suggesting it may not expose `640x360` for `YUV_420_888`.
- Required phone validation:
  - Native log should show `threads=4` when loading the NCNN model.
  - Copied app logs should include `Supported inference YUV sizes: ...`.
  - Compare `inference` timing and `inferenceFps` against the previous
    `threads=2` baseline of about `55-72ms` and `10 FPS`.
  - If 4 threads regress or heat/throttle quickly, revert NCNN threads to `2`
    and proceed to direct YUV preprocessing.

## Iteration 6 Preview Geometry Correction

User visual feedback after the low-resolution capture experiment:

- Preview still looked stretched vertically.
- Detection boxes looked too large, leaving too much empty space around targets.

Root cause analysis:

- `TextureView` was using an identity transform, so the camera buffer could be
  stretched to the full portrait view.
- Overlay mapping used `stretchMapping`, so boxes were mapped through separate X
  and Y scales instead of the same aspect-preserving transform.
- The previous inference size selection allowed a `320x240` 4:3 stream while
  preview was `1920x1080` 16:9, which can cause Camera HAL crop differences and
  worsen box alignment.

Fix:

- Preview `TextureView` now uses an aspect-preserving center-crop transform.
- Overlay mapping now uses the same center-crop geometry instead of stretch
  mapping.
- Inference stream size selection now prioritizes matching the preview aspect
  ratio. If `640x360` is unavailable, it should prefer a larger 16:9 stream such
  as `1280x720` over a smaller 4:3 stream such as `320x240`.

Validation target:

- Phone logs should no longer select `inference=320x240` when a 16:9 YUV size is
  available.
- The image should no longer look vertically stretched.
- Boxes may become tighter/aligned differently because preview and overlay now
  share center-crop geometry. If boxes are still loose after this, inspect YOLO
  raw output decode or class-specific box quality next.

Follow-up from phone screenshot:

- Applying `sensorToDisplayRotation` to the preview `TextureView` rotated the
  visible preview by 90 degrees on the user's phone.
- The preview display transform now keeps the preview buffer orientation as
  delivered by the camera preview surface and only applies aspect-preserving
  scale/crop.
- Frame preprocessing still rotates the `ImageReader` frame to upright before
  model input; do not confuse that inference-frame rotation with preview display
  rotation.

## Iteration 7 Manual Preview Direction Toggle

User clarified that emulator/PC cameras may provide wide landscape frames while
phone cameras may behave like tall portrait frames in the portrait app. The app
now exposes a small on-screen direction button:

- `Orig`: use the sensor/display rotation to choose the upright display aspect,
  but do not rotate preview pixels.
- `Rot`: use the same upright display aspect and additionally apply the
  sensor/display rotation to preview pixels.

Default remains `Orig` because the user's phone preview was rotated incorrectly
when manual preview rotation was forced. The toggle is for device-specific
camera behavior, especially emulator or external webcam validation.

Phone evidence after adding the toggle showed:

- `Orig`: direction was correct, but the image still looked stretched because
  preview display scaling used the raw landscape `1920x1080` buffer aspect.
- `Rot`: object size looked correct because display scaling used the upright
  `1080x1920` aspect, but the image was rotated sideways because preview pixels
  were also rotated.

Fix:

- `previewDisplaySizeForTransform()` now swaps preview display dimensions for
  90/270 degree sensor/display rotation regardless of button mode.
- `previewRotationDegrees()` remains controlled by the button. For `Orig`, it
  stays `0`; for `Rot`, it applies the sensor/display rotation.

Runtime logs now include:

- screen size: `screen=<width>x<height>`
- selected preview buffer size: `preview=<width>x<height>`
- selected inference buffer size: `inference=<width>x<height>`
- preview display size: `previewDisplay=<width>x<height>`
- preview rotation: `previewRotation=<degrees>`
- latest camera frame size: `cameraFrame=<width>x<height>`
- preview orientation mode: `orientation=original|rotated`

Frame preprocessing still rotates the ImageReader frame for model input; the
toggle only changes preview display transform.

## Iteration 8 Emulator Startup Safety

Observed emulator failure after a virtual-device reboot:

- Android restored directly into the app Activity.
- The UI appeared frozen, Home did not respond, but device rotation still
  reached the emulator.
- `adb devices` still worked and the app process was alive.
- `adb shell top` showed the app process in `D` state, `kswapd0` at about
  `85%` CPU, memory nearly full, and swap fully used.
- Logcat repeatedly showed camera server errors:
  `Camera3-OutputStream: Can't dequeue next output buffer: Connection timed out`
  and a camera binder callback taking about `138107ms`.

Root-cause interpretation:

- This was not a normal Kotlin UI-thread loop or immediate app crash.
- The emulator was restored directly into the app's auto camera startup path,
  opening preview and inference streams before the virtual device had enough
  headroom.
- The emulator then entered memory/camera-buffer pressure, which also delayed
  system Home/input handling.

Fix:

- `CameraStartupPolicy` detects emulator-like devices from Build fields.
- Physical phones keep `autoStartCamera=true`.
- Emulators default to `autoStartCamera=false`.
- The on-screen `Cam` button manually starts or stops camera capture. Stopping
  releases capture session, camera device, ImageReader, and camera thread.
- Startup/details logs include the camera startup policy and whether camera is
  currently enabled.

Validation target:

- On emulator cold start or Activity restore, app should remain responsive with
  camera stopped until the user taps `Start`.
- Pressing Home before tapping `Start` should work.
- After tapping `Start`, logs should show selected screen, preview, inference,
  camera frame size, and orientation mode.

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
