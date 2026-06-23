# Realtime Preview Overlay Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. This workspace is not a git repository, so commit steps are replaced with verification checkpoints.

**Goal:** Build the first working slice of the documented Android ONNX app: full-screen camera preview, independent detection overlay, `640x640` inference path metadata, settings/details panel, copyable class list and logs, and evidence-ready runtime metrics.

**Architecture:** Keep the existing Kotlin/View XML/Camera2 app, but separate display from inference. Camera2 outputs to a full-screen `TextureView` for smooth preview and an `ImageReader` for inference; model results update a custom `DetectionOverlayView` without blocking preview. Pure geometry/log/model-info logic is extracted into unit-testable Kotlin classes before wiring Android UI.

**Tech Stack:** Android Kotlin, Camera2, View XML, ONNX Runtime Android, ONNX Runtime Extensions, JUnit4 host unit tests, adb-based device verification.

---

## File Structure

- Create `android/app/src/main/java/ai/onnxruntime/example/objectdetection/DetectionModels.kt`
  - `DetectionBox`, `OverlayDetection`, `FrameTransform`, `PreviewMetrics`, and small immutable data models.
- Create `android/app/src/main/java/ai/onnxruntime/example/objectdetection/CoordinateMapper.kt`
  - Maps model-space boxes to preview View coordinates using scale, padding, rotation-aware frame size, and preview crop.
- Create `android/app/src/main/java/ai/onnxruntime/example/objectdetection/AppLogBuffer.kt`
  - Keeps recent log lines, supports clear/copy text, enforces max line count.
- Create `android/app/src/main/java/ai/onnxruntime/example/objectdetection/ModelDetails.kt`
  - Builds displayable model/class/session/camera details.
- Create `android/app/src/main/java/ai/onnxruntime/example/objectdetection/DetectionOverlayView.kt`
  - Draws boxes and labels over the preview; only updates when inference results arrive.
- Modify `android/app/src/main/java/ai/onnxruntime/example/objectdetection/ObjectDetector.kt`
  - Return box data without forcing preview display to use `image_out`.
- Modify `android/app/src/main/java/ai/onnxruntime/example/objectdetection/MainActivity.kt`
  - Use `TextureView` preview surface + `ImageReader` inference surface, update overlay, show details dialog, expose metrics.
- Modify `android/app/src/main/res/layout/activity_main.xml`
  - Full-screen `TextureView`, overlay view, compact HUD, settings button; remove default bottom log panel from main view.
- Modify `android/app/src/main/res/values/strings.xml`
  - Add settings/copy/log/model labels.
- Add/modify unit tests under `android/app/src/test/java/ai/onnxruntime/example/objectdetection/`.

## Task 1: Baseline Verification

**Files:** none.

- [ ] **Step 1: Run baseline unit tests**

Run:

```powershell
cd D:\app\onnx02\android
.\gradlew.bat :app:testDebugUnitTest
```

Expected: exit code `0`. If dependencies or existing tests fail before code changes, record the exact output and continue only after deciding whether the failure is environmental.

- [ ] **Step 2: Run baseline debug build**

Run:

```powershell
cd D:\app\onnx02\android
.\gradlew.bat :app:assembleDebug
```

Expected: exit code `0`; `android/app/build/outputs/apk/debug/app-debug.apk` exists and size is `> 0`.

## Task 2: Add Geometry Mapping With TDD

**Files:**
- Create: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/DetectionModels.kt`
- Create: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/CoordinateMapper.kt`
- Create: `android/app/src/test/java/ai/onnxruntime/example/objectdetection/CoordinateMapperTest.kt`

- [ ] **Step 1: Write failing tests**

Create `CoordinateMapperTest.kt` with tests for:

```kotlin
@Test fun maps_center_box_from_model_space_to_preview_space()
@Test fun removes_letterbox_padding_before_mapping()
@Test fun clamps_boxes_to_preview_bounds()
```

The tests should instantiate `FrameTransform(modelInputWidth = 640, modelInputHeight = 640, sourceWidth = 1280, sourceHeight = 720, previewWidth = 1920, previewHeight = 1080, letterboxScale = 0.5f, letterboxPadX = 0f, letterboxPadY = 140f, previewScale = 1.5f, previewOffsetX = 0f, previewOffsetY = 0f)` and assert exact mapped coordinates with `0.5f` tolerance.

- [ ] **Step 2: Verify RED**

Run:

```powershell
cd D:\app\onnx02\android
.\gradlew.bat :app:testDebugUnitTest --tests ai.onnxruntime.example.objectdetection.CoordinateMapperTest
```

Expected: fails because `FrameTransform`, `DetectionBox`, or `CoordinateMapper` does not exist.

- [ ] **Step 3: Implement minimal geometry models and mapper**

Add:

```kotlin
internal data class DetectionBox(val centerX: Float, val centerY: Float, val width: Float, val height: Float, val score: Float, val classIndex: Int)
internal data class OverlayDetection(val left: Float, val top: Float, val right: Float, val bottom: Float, val score: Float, val classIndex: Int)
internal data class FrameTransform(...)
internal object CoordinateMapper { fun map(box: DetectionBox, transform: FrameTransform): OverlayDetection }
```

Mapping formula:

```text
model left/top/right/bottom
-> subtract letterboxPadX/Y
-> divide by letterboxScale
-> multiply by previewScale
-> add previewOffsetX/Y
-> clamp to [0, previewWidth] and [0, previewHeight]
```

- [ ] **Step 4: Verify GREEN**

Run the same targeted test command. Expected: all `CoordinateMapperTest` tests pass.

## Task 3: Add Log Buffer and Model Details With TDD

**Files:**
- Create: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/AppLogBuffer.kt`
- Create: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/ModelDetails.kt`
- Create: `android/app/src/test/java/ai/onnxruntime/example/objectdetection/AppLogBufferTest.kt`
- Create: `android/app/src/test/java/ai/onnxruntime/example/objectdetection/ModelDetailsTest.kt`

- [ ] **Step 1: Write failing tests**

`AppLogBufferTest` covers:

```kotlin
@Test fun keeps_only_latest_max_lines()
@Test fun copy_text_contains_all_current_lines()
@Test fun clear_removes_lines()
```

`ModelDetailsTest` covers:

```kotlin
@Test fun formats_model_and_camera_details_with_required_fields()
@Test fun formats_class_list_with_line_count()
```

- [ ] **Step 2: Verify RED**

Run:

```powershell
cd D:\app\onnx02\android
.\gradlew.bat :app:testDebugUnitTest --tests ai.onnxruntime.example.objectdetection.AppLogBufferTest --tests ai.onnxruntime.example.objectdetection.ModelDetailsTest
```

Expected: fails because new classes do not exist.

- [ ] **Step 3: Implement minimal classes**

`AppLogBuffer` must expose `add(message: String)`, `clear()`, `lines(): List<String>`, and `copyText(): String`, with max line count enforced.

`ModelDetails` must expose immutable data classes for model/camera state and formatter methods returning plain text for the settings dialog.

- [ ] **Step 4: Verify GREEN**

Run the same targeted tests. Expected: all pass.

## Task 4: Add Overlay View

**Files:**
- Create: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/DetectionOverlayView.kt`
- Add test if Robolectric is not introduced: exercise label formatting through pure methods in existing unit tests.

- [ ] **Step 1: Implement overlay drawing**

Create a custom `View` that:

- Stores `List<OverlayDetection>`, `List<String>`, and `lastInferenceMs`.
- Exposes `setDetections(detections, classes, inferenceMs)`.
- Calls `invalidate()` only when new inference results arrive.
- Draws boxes with stroke and readable labels.
- Clamps labels inside the View bounds.

- [ ] **Step 2: Build-check overlay**

Run:

```powershell
cd D:\app\onnx02\android
.\gradlew.bat :app:assembleDebug
```

Expected: compile succeeds.

## Task 5: Update Layout to Full-Screen Preview and Details Entry

**Files:**
- Modify: `android/app/src/main/res/layout/activity_main.xml`
- Modify: `android/app/src/main/res/values/strings.xml`

- [ ] **Step 1: Replace main view structure**

Use a root `FrameLayout` containing:

- `TextureView` with id `preview_texture_view`, match parent.
- `DetectionOverlayView` with id `detection_overlay_view`, match parent.
- compact `TextView` HUD at top-start or top-end.
- small `Button` or `ImageButton` with id `settings_button`.

Remove the default bottom log panel from the main screen.

- [ ] **Step 2: Add strings**

Add strings for settings, copy logs, copy classes, clear logs, model details, camera details, and class list.

- [ ] **Step 3: Build-check resources**

Run `.\gradlew.bat :app:assembleDebug`. Expected: resource compilation succeeds.

## Task 6: Refactor MainActivity Camera Preview and Overlay Wiring

**Files:**
- Modify: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/MainActivity.kt`
- Modify: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/ObjectDetector.kt`

- [ ] **Step 1: Wire views**

Replace `ImageView outputImage` with:

- `TextureView previewTextureView`
- `DetectionOverlayView detectionOverlayView`
- `TextView hudTextView`
- `View settingsButton`

- [ ] **Step 2: Configure Camera2 dual outputs**

Create capture session with both:

- `Surface(previewTextureView.surfaceTexture)` for display.
- `imageReader.surface` for inference.

Set the repeating request targets to both surfaces.

- [ ] **Step 3: Keep inference path single-flight**

Retain `AtomicBoolean isProcessingFrame`, `droppedFrames`, and min interval behavior. The preview surface must continue receiving frames regardless of inference state.

- [ ] **Step 4: Update overlay instead of preview bitmap**

After `objectDetector.detect`, convert `result.outputBox` to `DetectionBox`, map through `CoordinateMapper`, and call `detectionOverlayView.setDetections(...)`. Do not call `ImageView.setImageBitmap` for the main display.

- [ ] **Step 5: Add settings dialog**

Clicking settings opens an `AlertDialog` with scrollable text sections:

- model details
- camera details
- class list
- logs

Add buttons/actions for copy logs, copy classes, clear logs, and close.

- [ ] **Step 6: Build-check and targeted tests**

Run:

```powershell
cd D:\app\onnx02\android
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

Expected: unit tests pass and debug APK builds.

## Task 7: Device Smoke Verification

**Files:** no source edits unless verification exposes a bug.

- [ ] **Step 1: Confirm devices**

Run:

```powershell
D:\app\android_sdk\platform-tools\adb.exe devices -l
```

Expected: at least one `device` row. Prefer USB device `10AEBX1X91000LD` for camera validation.

- [ ] **Step 2: Install and launch**

Run:

```powershell
cd D:\app\onnx02\android
D:\app\android_sdk\platform-tools\adb.exe -s 10AEBX1X91000LD install -r app\build\outputs\apk\debug\app-debug.apk
D:\app\android_sdk\platform-tools\adb.exe -s 10AEBX1X91000LD shell am start -n ai.onnxruntime.example.objectdetection/.MainActivity
```

Expected: app launches without `FATAL EXCEPTION`.

- [ ] **Step 3: Collect evidence**

Collect:

```powershell
D:\app\android_sdk\platform-tools\adb.exe -s 10AEBX1X91000LD logcat -d > artifacts\acceptance\latest\runtime-logcat.txt
D:\app\android_sdk\platform-tools\adb.exe -s 10AEBX1X91000LD shell dumpsys meminfo ai.onnxruntime.example.objectdetection > artifacts\acceptance\latest\meminfo.txt
```

Expected: logs show camera opened, preview stream started, inference results or recoverable inference errors; no fatal crash.

## Self-Review

- Spec coverage: This plan covers preview/inference separation, overlay frame updates, settings/model/camera/class/log visibility, copyable logs/classes, and evidence-ready checks. It does not yet fully implement 10-minute memory acceptance or automated metrics CSV; those remain device acceptance work after the first working slice.
- Placeholder scan: no TODO/TBD placeholders are present.
- Type consistency: geometry types are introduced before overlay/MainActivity consumes them.
