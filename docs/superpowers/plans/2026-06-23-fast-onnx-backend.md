# Fast ONNX Backend Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a first fast detector version from the current ONNX model by trying ONNX Runtime NNAPI/XNNPACK before falling back to CPU.

**Architecture:** Keep the current Camera2, preprocessing, YOLO postprocess, and overlay pipeline. Extract ONNX session creation into a tested factory that records the requested backend, selected backend, and fallback reason for the details panel and logs.

**Tech Stack:** Kotlin, ONNX Runtime Android 1.26.0, Camera2, Gradle unit tests.

---

### Task 1: Backend Option Model

**Files:**
- Create: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/DetectorBackend.kt`
- Test: `android/app/src/test/java/ai/onnxruntime/example/objectdetection/DetectorBackendTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Test

class DetectorBackendTest {
    @Test
    fun fastModeTriesNnapiThenXnnpackThenCpu() {
        assertEquals(
            listOf(DetectorBackend.NNAPI, DetectorBackend.XNNPACK, DetectorBackend.CPU),
            DetectorBackend.fastFallbackOrder()
        )
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

```powershell
cd D:\app\onnx02\android
$env:JAVA_HOME='C:\Users\Administrator\.jdks\jbr-17.0.14'
$env:GRADLE_USER_HOME='C:\Users\Administrator\.gradle'
.\gradlew.bat --no-daemon :app:testDebugUnitTest --tests "ai.onnxruntime.example.objectdetection.DetectorBackendTest"
```

Expected: compilation fails because `DetectorBackend` does not exist.

- [ ] **Step 3: Implement the enum**

```kotlin
package ai.onnxruntime.example.objectdetection

internal enum class DetectorBackend(val displayName: String) {
    CPU("ONNX CPU"),
    NNAPI("ONNX NNAPI"),
    XNNPACK("ONNX XNNPACK");

    companion object {
        fun fastFallbackOrder(): List<DetectorBackend> {
            return listOf(NNAPI, XNNPACK, CPU)
        }
    }
}
```

- [ ] **Step 4: Verify**

Run the focused test and expect exit code `0`.

### Task 2: Session Factory

**Files:**
- Create: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/OrtSessionFactory.kt`
- Test: `android/app/src/test/java/ai/onnxruntime/example/objectdetection/OrtSessionFactoryTest.kt`
- Modify: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/MainActivity.kt`
- Modify: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/ModelDetails.kt`

- [ ] **Step 1: Write the failing pure unit test**

```kotlin
package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Test

class OrtSessionFactoryTest {
    @Test
    fun selectedBackendTextIncludesFallbackReasonWhenPresent() {
        val metadata = OrtSessionFactory.Metadata(
            requestedBackend = DetectorBackend.NNAPI,
            selectedBackend = DetectorBackend.CPU,
            fallbackReason = "NNAPI init failed"
        )

        assertEquals(
            "ONNX CPU (requested ONNX NNAPI; fallback: NNAPI init failed)",
            metadata.displayText()
        )
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

```powershell
.\gradlew.bat --no-daemon :app:testDebugUnitTest --tests "ai.onnxruntime.example.objectdetection.OrtSessionFactoryTest"
```

Expected: compilation fails because `OrtSessionFactory` does not exist.

- [ ] **Step 3: Implement factory metadata and session creation**

Create a factory with:

- `Metadata(requestedBackend, selectedBackend, fallbackReason)`
- `createFastSession(env, modelBytes)` that tries `DetectorBackend.fastFallbackOrder()`
- `createOptionsFor(backend)` that always sets graph optimization and intra-op threads
- `NNAPI` path calls `sessionOptions.addNnapi()`
- `XNNPACK` path calls `sessionOptions.addXnnpack(mapOf("intra_op_num_threads" to RealtimePerformanceConfig.INTRA_OP_THREADS.toString()))`
- `CPU` path uses current CPU options

Move current session creation in `MainActivity` to the factory and append a log
line with `metadata.displayText()`.

- [ ] **Step 4: Verify**

Run focused tests and full unit tests.

### Task 3: Details Panel And Evidence

**Files:**
- Modify: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/ModelDetails.kt`
- Modify: `android/app/src/main/java/ai/onnxruntime/example/objectdetection/MainActivity.kt`
- Modify: `spec/performance-optimization.md`
- Modify: `AGENTS.md`

- [ ] **Step 1: Add backend field test**

Extend `ModelDetailsTest` so formatted model details include a line starting
with `Backend:`.

- [ ] **Step 2: Implement backend display**

Add `backend` to `ModelDetails`, include it in formatted details, and pass
`sessionMetadata.displayText()` from `MainActivity`.

- [ ] **Step 3: Verify build and emulator smoke**

Run:

```powershell
.\gradlew.bat --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

Install on `emulator-5554`, launch, capture screenshot and logcat under
`artifacts/performance/`.

Expected:

- build succeeds;
- app starts;
- logs include selected backend;
- if NNAPI/XNNPACK cannot initialize, fallback is logged and ONNX CPU still runs.
