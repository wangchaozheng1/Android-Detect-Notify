# Performance Optimization Spec

Status: draft, created 2026-06-23.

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

1. Benchmark ONNX Runtime fast backends in this order: NNAPI, XNNPACK, CPU
   fallback. The selected backend must be logged and shown in the details panel.
2. Replace JPEG-based preprocessing with direct YUV to 640x640 RGB NCHW tensor
   conversion.
3. Benchmark `INTRA_OP_THREADS` values `1`, `2`, and `4` on emulator and phone.
4. If ONNX Runtime remains far behind the Ultralytics APK, evaluate an NCNN
   export path as a separate runtime integration.

## Evidence Requirements

Each performance run should collect:

- APK commit SHA.
- Device or emulator model.
- Model file name and SHA-256 prefix.
- 60 second copied app log or logcat sample containing stage timing lines.
- Mean and observed range for inference FPS and total frame time.
- Screenshot showing HUD after at least 10 seconds of runtime.
