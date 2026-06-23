# Inference Performance Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Remove the current artificial inference FPS cap and add per-frame timing evidence for the Android raw YOLO path.

**Architecture:** Keep the Camera2, ImageReader, and ONNX Runtime architecture unchanged. Add a small tested config object and a timing value object, then thread timing data through `PreparedFrame` and the existing frame log line.

**Tech Stack:** Kotlin, Android View XML, Camera2, ONNX Runtime Android, Gradle unit tests.

---

### Task 1: Performance Config

**Files:**
- Create: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/RealtimePerformanceConfig.kt`
- Test: `android/app/src/test/java/ai/onnxruntime/example/objectdetection/RealtimePerformanceConfigTest.kt`
- Modify: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/MainActivity.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RealtimePerformanceConfigTest {
    @Test
    fun minimumInferenceIntervalDoesNotCapBelowTwentyFps() {
        assertTrue(RealtimePerformanceConfig.MIN_INFERENCE_INTERVAL_MS <= 50L)
    }

    @Test
    fun singleFrameInFlightRemainsTheQueueControl() {
        assertEquals(1, RealtimePerformanceConfig.MAX_IN_FLIGHT_FRAMES)
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run:

```powershell
cd D:\app\onnx02\android
$env:JAVA_HOME='C:\Users\Administrator\.jdks\jbr-17.0.14'
$env:GRADLE_USER_HOME='C:\Users\Administrator\.gradle'
.\gradlew.bat --no-daemon :app:testDebugUnitTest --tests "ai.onnxruntime.example.objectdetection.RealtimePerformanceConfigTest"
```

Expected: compilation fails because `RealtimePerformanceConfig` does not exist.

- [ ] **Step 3: Implement minimal config and wire constants**

Create:

```kotlin
package ai.onnxruntime.example.objectdetection

internal object RealtimePerformanceConfig {
    const val MIN_INFERENCE_INTERVAL_MS = 0L
    const val MAX_IN_FLIGHT_FRAMES = 1
    const val INTRA_OP_THREADS = 2
}
```

In `MainActivity`, replace uses of private constants with
`RealtimePerformanceConfig.MIN_INFERENCE_INTERVAL_MS` and
`RealtimePerformanceConfig.INTRA_OP_THREADS`.

- [ ] **Step 4: Run the focused test and then all unit tests**

Run the focused command above, then:

```powershell
.\gradlew.bat --no-daemon :app:testDebugUnitTest
```

Expected: both commands exit `0`.

### Task 2: Stage Timing

**Files:**
- Create: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/FrameTiming.kt`
- Test: `android/app/src/test/java/ai/onnxruntime/example/objectdetection/FrameTimingTest.kt`
- Modify: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/DetectionModels.kt`
- Modify: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/MainActivity.kt`

- [ ] **Step 1: Write the failing timing test**

```kotlin
package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameTimingTest {
    @Test
    fun totalMsAddsMeasuredStages() {
        val timing = FrameTiming(
            preprocessMs = 11.5,
            inferenceMs = 22.0,
            postprocessMs = 3.5
        )

        assertEquals(37.0, timing.totalMs, 0.0001)
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run:

```powershell
.\gradlew.bat --no-daemon :app:testDebugUnitTest --tests "ai.onnxruntime.example.objectdetection.FrameTimingTest"
```

Expected: compilation fails because `FrameTiming` does not exist.

- [ ] **Step 3: Implement timing model and logging**

Create:

```kotlin
package ai.onnxruntime.example.objectdetection

internal data class FrameTiming(
    val preprocessMs: Double,
    val inferenceMs: Double = 0.0,
    val postprocessMs: Double = 0.0
) {
    val totalMs: Double
        get() = preprocessMs + inferenceMs + postprocessMs

    fun withInference(inferenceMs: Double): FrameTiming {
        return copy(inferenceMs = inferenceMs)
    }

    fun withPostprocess(postprocessMs: Double): FrameTiming {
        return copy(postprocessMs = postprocessMs)
    }
}
```

Add `timing: FrameTiming` to `PreparedFrame`. Measure `image.toPreparedFrame`
duration in `onImageAvailable`, measure ONNX run separately in
`runObjectDetection`, measure mapping/postprocess duration around
`CoordinateMapper.map`, and append the stage values to the existing frame log
line.

- [ ] **Step 4: Run focused and full verification**

Run:

```powershell
.\gradlew.bat --no-daemon :app:testDebugUnitTest --tests "ai.onnxruntime.example.objectdetection.FrameTimingTest"
.\gradlew.bat --no-daemon :app:testDebugUnitTest
.\gradlew.bat --no-daemon :app:assembleDebug
```

Expected: all commands exit `0`.

### Task 3: Emulator Smoke Evidence

**Files:**
- Evidence only: `artifacts/performance/YYYY-MM-DD_HHMM/`

- [ ] **Step 1: Install and launch APK on emulator**

Run:

```powershell
D:\app\android_sdk\platform-tools\adb.exe -s emulator-5554 install -r -g D:\app\onnx02\android\app\build\outputs\apk\debug\app-debug.apk
D:\app\android_sdk\platform-tools\adb.exe -s emulator-5554 shell am start -n ai.onnxruntime.example.objectdetection/.MainActivity
```

Expected: install prints `Success`; app starts without `FATAL EXCEPTION`.

- [ ] **Step 2: Capture screenshot and logcat sample**

Run:

```powershell
D:\app\android_sdk\platform-tools\adb.exe -s emulator-5554 exec-out screencap -p > artifacts\performance\latest\screen.png
D:\app\android_sdk\platform-tools\adb.exe -s emulator-5554 logcat -d -t 300 > artifacts\performance\latest\logcat.txt
```

Expected: screenshot exists and logcat contains no `FATAL EXCEPTION` for the app.

- [ ] **Step 3: Commit implementation**

Run:

```powershell
git add android/app/src/main/java android/app/src/test/java docs/superpowers spec AGENTS.md .gitignore
git commit -m "Measure inference performance stages"
```

Expected: commit succeeds with the tested performance instrumentation.
