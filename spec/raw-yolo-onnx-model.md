# Raw YOLO ONNX Model Contract

Status: draft, created for the Android tensor-input inference path.

## Goal

The Android app should accept a standard YOLO ONNX model exported from a trained `.pt`
file without embedded image preprocessing or embedded NMS. The app owns image
preprocessing, confidence filtering, class selection, NMS, and coordinate mapping.

## Expected Export

Recommended Ultralytics export shape:

```bash
yolo export model=best.pt format=onnx imgsz=640 opset=12 simplify=True nms=False
```

The important contract is `nms=False`: NMS must be performed by the Android app.
The model should not require image byte input, image decoding custom ops, or
ONNX Runtime Extensions preprocessing operators.

## Model Input

The app creates one input tensor:

```text
type: FLOAT32
shape: [1, 3, 640, 640]
layout: NCHW
color: RGB
range: 0.0 .. 1.0
preprocess: camera frame -> upright bitmap -> letterbox 640x640 -> RGB float tensor
```

The app uses the first model input name reported by ONNX Runtime, so the input
may be named `images`, `input`, or another exporter-specific name.

Current performance instrumentation logs preprocessing, ONNX Runtime execution,
postprocessing, and total frame time separately. The current preprocessing path
is intentionally documented as bitmap-based; direct YUV to tensor conversion is
the next planned optimization, not the current contract.

## Supported Raw Output Layouts

The app-side parser supports these common YOLO layouts:

```text
[1, attributes, candidates]  e.g. [1, 84, 8400]
[1, candidates, attributes]  e.g. [1, 8400, 84]
```

For YOLOv8/YOLO11 style models without objectness:

```text
attributes = 4 + class_count
[center_x, center_y, width, height, class0_score, class1_score, ...]
```

For YOLOv5 style models with objectness:

```text
attributes = 5 + class_count
[center_x, center_y, width, height, objectness, class0_score, class1_score, ...]
final_score = objectness * best_class_score
```

Coordinates are expected in 640x640 model-input pixel space. The existing
coordinate mapper removes letterbox padding, scales back to the camera frame,
and then maps to the preview view.

## Postprocessing Defaults

```text
confidence threshold: 0.25
NMS IoU threshold: 0.45
NMS mode: class-aware
```

Class names are read from ONNX custom metadata first. Supported metadata keys:

```text
names
classes
class_names
labels
```

Ultralytics ONNX exports commonly store `names` as a Python-style dictionary,
for example `{0: 'person', 1: 'bicycle'}`. The app also accepts JSON-like
numeric dictionaries and quoted lists. The parsed class count is used when
interpreting YOLO output attributes.

Fallback class list when metadata is missing or unparseable:

```text
android/app/src/main/res/raw/classes.txt
```

## Model Placement

Preferred model file for local builds:

```text
android/app/src/main/assets/yolov8n.onnx
```

The bundled legacy sample model is `yolov8n_with_pre_post_processing.onnx`; it is
not the target contract for this path because it expects encoded image bytes and
contains model-side preprocessing/postprocessing.

## Acceptance Evidence

When validating a new model, collect:

- Settings panel text showing input/output names, shapes, class count, model
  size/hash, and ORT version.
- A screenshot or video showing preview FPS, inference FPS, objects count, and
  boxes aligned with visible targets.
- Logcat proving there are no repeated ONNX Runtime shape/type errors.
- Unit test output for `YoloPostProcessorTest`, `ImageTensorConverterTest`, and
  `ModelClassMetadataParserTest`.
