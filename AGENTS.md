# AGENTS.md

本文件是这个仓库给 AI 编码助手使用的 harness 文档。AI 开始工作前应先读本文件，再按需读取 `spec/` 下的具体项目规格。

## 项目目标

本项目目标是开发一个 Android ONNX 实时推理软件：在 Android 设备上采集相机画面，使用 ONNX Runtime 在端侧进行实时目标检测或其他视觉模型推理，并把推理结果、FPS、延迟和运行日志清晰地显示给用户。

当前代码基于 ONNX Runtime Mobile Object Detection Android sample 改造，已经从“点击按钮处理静态图片”的示例，演进为 Camera2 实时帧采集 + ONNX Runtime Extensions 推理 + 结果 overlay 展示的雏形。

## 当前技术栈

- Android 工程位于 `android/`。
- Kotlin + Android View XML，不使用 Jetpack Compose。
- Android Gradle Plugin: `7.3.1`。
- Kotlin Gradle plugin: `1.7.20`。
- `compileSdk 32`，`targetSdk 32`，`minSdk 24`。
- 运行时依赖：
  - `com.microsoft.onnxruntime:onnxruntime-android:latest.release`
  - `com.microsoft.onnxruntime:onnxruntime-extensions-android:latest.release`
- 当前包名：`ai.onnxruntime.example.objectdetection`。
- 当前模型：`android/app/src/main/assets/yolov8n.onnx`，即 Ultralytics 导出的 raw YOLO ONNX 模型，不带模型内预处理和 NMS。
- 当前类别来源：优先读取 ONNX custom metadata 中的 `names` / `classes` / `class_names` / `labels`；缺失或解析失败时回退到 `android/app/src/main/res/raw/classes.txt`。

## 仓库结构

```text
.
├── AGENTS.md
├── spec/
│   ├── realtime-onnx-android.md
│   └── acceptance-criteria.md
└── android/
    ├── README.md
    ├── build.gradle
    ├── settings.gradle
    ├── gradle.properties
    ├── gradlew
    ├── gradlew.bat
    ├── images/
    └── app/
        ├── build.gradle
        ├── proguard-rules.pro
        └── src/
            ├── main/
            │   ├── AndroidManifest.xml
            │   ├── java/ai/onnxruntime/example/objectdetection/
            │   │   ├── MainActivity.kt
            │   │   └── ObjectDetector.kt
            │   ├── res/
            │   │   ├── layout/activity_main.xml
            │   │   ├── raw/classes.txt
            │   │   └── raw/yolov8n_with_pre_post_processing.onnx
            │   └── assets/yolov8n.onnx
            ├── test/
            └── androidTest/
```

`android/app/build/` 和其他 Gradle 构建产物不是源代码。AI 默认不要读取、总结、修改或提交这些产物，除非用户明确要求分析构建输出。

## 主要代码职责

- `MainActivity.kt`
  - 初始化 ONNX Runtime 环境和 session。
  - 注册 ONNX Runtime Extensions custom op library。
  - 管理 Camera2 权限、设备选择、`ImageReader`、capture session 和生命周期释放。
  - 将 `YUV_420_888` 相机帧转换成 upright JPEG bytes。
  - 用协程在后台线程执行推理，并在主线程更新画面、FPS 和日志。
  - 通过单帧 in-flight 标记和最小推理间隔丢弃过载帧，避免推理队列无限堆积。
  - 目标架构中，预览显示和检测框绘制应分离：相机预览流尽量全屏流畅显示，推理结果只更新 overlay 检测框。

- `ObjectDetector.kt`
  - 将 letterbox 后的 `640x640` 相机帧转换为 RGB NCHW `FLOAT32` tensor。
  - 使用 ONNX Runtime 报告的第一个输入名执行 raw YOLO 模型。
  - 读取第一个浮点输出，解析 YOLOv8/YOLO11 常见 `[1, 84, 8400]` / `[1, 8400, 84]` 输出，并执行 App 侧 confidence filtering + class-aware NMS。

- `activity_main.xml`
  - 全屏展示推理输出图像。
  - 叠加模型信息、FPS/对象数量/耗时和底部日志区域。

## AI 工作流程

1. 先读 `AGENTS.md`。
2. 再读 `spec/` 中和任务相关的规格文件，尤其是 `spec/realtime-onnx-android.md` 和 `spec/acceptance-criteria.md`。
3. 修改功能时，优先保持现有架构：Camera2 + `ImageReader` + 后台推理 + 主线程渲染。
4. 行为或目标发生变化时，同步更新 `spec/`。不要只改代码不改规格。
5. 修改 Gradle、依赖、包名、模型输入输出、相机管线、线程模型或资源释放逻辑前，先确认是否会影响实时推理目标。
6. 保持改动范围小。除非任务要求，不做大规模重构、迁移 Compose、迁移 CameraX、升级 AGP 或替换模型格式。
7. 任何相机帧、`Image`、ONNX tensor/session、bitmap 等资源相关代码，都要优先考虑关闭、释放、生命周期和内存压力。
8. 交付或声明测试通过前，必须按 `spec/acceptance-criteria.md` 收集证据；没有命令输出、截图、录屏、日志或 metrics 的项目不得写成通过。

## 实现约束

### 实时推理约束

- 不允许在主线程执行模型推理、YUV 转 JPEG、大图像解码或高成本后处理。
- 默认同一时间只允许一个推理任务在运行；过载帧应该丢弃，而不是排队。
- 预览 FPS 不应被推理 FPS 绑住。画面流畅刷新，检测框按成功推理结果到达频率更新。
- 推理输入目标尺寸为 `640x640`；显示预览应尽量使用屏幕可用像素和相机预览能力，例如 1080p 屏尽量显示 1080p 级别预览。
- 检测框必须从模型输入坐标映射回预览坐标。若使用 letterbox、裁剪或旋转，必须把 scale、padding、crop offset 和 orientation 纳入映射。
- `ImageReader` 获取到的 `Image` 必须在所有路径上关闭。
- 目标实现中预览分辨率和推理分辨率应分离。预览追求屏幕级清晰度，推理输入固定为 `640x640`。
- 旧的 `480x360` 低延迟档位只适合早期原型或设备性能不足时的推理流降级；提高预览或采集分辨率前必须评估延迟、内存和发热。
- 预览 FPS、推理 FPS、推理耗时和 dropped frame 计数属于核心调试信息，不要随意删除。

### ONNX Runtime 约束

- `OrtEnvironment` 和 `OrtSession` 应随 Activity 生命周期创建和关闭，避免重复创建 session。
- 当前主模型不依赖模型内预处理或 NMS；App 侧负责 letterbox、RGB NCHW float tensor 转换、confidence filtering 和 class-aware NMS。
- 当前模型契约是：
  - 模型文件：`android/app/src/main/assets/yolov8n.onnx`
  - 输入类型：`FLOAT32`
  - 输入 shape：`[1, 3, 640, 640]`
  - 输入布局：RGB NCHW，数值范围 `0.0..1.0`
  - 输出：第一个浮点输出应为 YOLO raw candidates，支持 `[1, attributes, candidates]` 或 `[1, candidates, attributes]`
- 类别名优先从 ONNX metadata 读取；若目标模型没有写入类别名，才维护 `classes.txt` 作为回退。
- 旧模型 `yolov8n_with_pre_post_processing.onnx` 是遗留样例模型，期望 encoded image bytes 输入和模型内 pre/post-processing，不是当前 raw YOLO 主路径。
- 更换模型时必须同步更新 `ObjectDetector.kt` / 后处理配置、ONNX metadata 或 `classes.txt`、规格文档和 smoke test 说明。
- 模型信息面板应尽量展示模型文件、大小、ONNX Runtime 版本、输入输出名、shape/type、推理输入尺寸和 class 列表。ONNX IR/opset 等不能稳定从运行时读取的信息，应通过旁路 `model_info.json` 维护。

### Android/Camera 约束

- 保持 Camera2 生命周期完整：`onResume` 可恢复，`onPause` 停止相机并释放 session/device/reader/thread。
- 当前阶段只支持竖屏 portrait，Activity 应锁定竖屏；不要为了横屏/多方向支持引入额外预览旋转逻辑，除非后续规格明确要求。
- 权限失败、相机打开失败、session 配置失败、帧转换失败、推理失败都要有日志或用户可见反馈，避免静默黑屏。
- 旋转处理要考虑前后摄像头差异。
- UI 更新只能在主线程进行。
- 详细设置面板应集中展示模型信息、相机状态、class 列表和日志；class 列表和日志必须支持复制。
- 主界面尽量全屏显示预览，只保留轻量 HUD 和设置入口，不默认展开大面积日志。
- 预览流和 ImageReader 推理流应优先选择相同画幅比例；如果分辨率不同，也必须保持同一 aspect ratio，避免相机 HAL 为不同 stream 做不同裁剪导致 overlay 框错位。
- 预览显示采用 center-crop 全屏裁剪时，overlay 坐标映射必须使用同一套 center-crop scale/offset；不得让预览用一套裁剪、检测框用另一套裁剪。

### 依赖和工程约束

- 当前工程较老，默认不要为了单个功能升级 AGP/Kotlin/SDK 或迁移构建系统。
- `latest.release` 依赖便于示例运行，但不利于可复现构建；如果进入发布阶段，应在规格中讨论并固定版本。
- 不要把大模型、生成文件或构建产物随意加入源目录。模型资产放入 `res/raw` 前要考虑 APK 体积和加载方式。
- `android/local.properties` 是本机环境文件，不要把其中路径当成通用配置写进文档或代码。

## 常用命令

在 Windows PowerShell 中从 `android/` 目录运行：

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:connectedDebugAndroidTest
```

`connectedDebugAndroidTest` 需要连接 Android 设备或启动模拟器。首次构建可能需要下载 Gradle/Android/ONNX 依赖。

## 模拟器测试约定

后续优先使用 Android Emulator 复验实时预览和 overlay 几何关系，减少真机 USB 权限、安装确认和画面不可控的问题。

- 本机 emulator 位于 `D:\app\android_sdk\emulator\emulator.exe`。
- 可用摄像头相关参数：
  - `-webcam-list`：列出宿主机可用摄像头。
  - `-camera-back webcam0` / `-camera-front webcam0`：把宿主机摄像头绑定为模拟器相机。
- 标准 Android Emulator 不能直接把 mp4 文件作为 camera 输入。若要用固定 mp4 画面复验，应使用 OBS / 虚拟摄像头软件播放 mp4，并把虚拟摄像头暴露给 emulator，例如启动后在 `-webcam-list` 中显示为 `webcam0`。
- 当前环境已发现 Android 37 x86_64 system image，但 `emulator -list-avds` 暂无 AVD；若要正式切换到模拟器复验，需要先通过 Android Studio Device Manager 或可用的 `avdmanager` 创建 AVD。
- 预览/框匹配问题必须使用包含可识别物体和固定画幅的视频源或摄像头源验证；截图应包含 HUD、检测框、目标物体边缘和详情面板中的 preview/inference 尺寸。

## 规格文件约定

- `spec/` 存放具体项目规格，不放临时日志或构建输出。
- 当前主规格：`spec/realtime-onnx-android.md`。
- 当前验收标准：`spec/acceptance-criteria.md`。
- 新增重大功能时，可以新增独立规格，例如：
  - `spec/model-management.md`
  - `spec/performance-benchmark.md`
  - `spec/ui-controls.md`
- 规格应写清楚：目标、非目标、当前基线、数据流、功能需求、性能要求、错误处理、测试方式和未决问题。
- 验收标准应写清楚：量化阈值、测试步骤、通过条件、证据类型和报告模板。能量化的项目必须给出具体数字。

## 当前优先级

1. 稳定实时相机推理链路。
2. 分离全屏预览流和 `640x640` 推理流，让画面流畅，检测框按推理结果更新。
3. 明确模型输入输出契约，降低更换模型时的风险。
4. 保持 UI 简洁可调试：全屏画面、overlay 检测框、FPS、延迟、设置面板和可复制日志。
5. 建立可复用的 smoke test 和设备测试流程。
6. 后续再讨论模型管理、参数配置、截图/录像、性能基准、发布包体积优化等扩展。

## Current Performance Focus

- Current optimization spec: `spec/performance-optimization.md`.
- The app must not use an artificial minimum inference interval to cap FPS below
  20. Queue control should come from the single in-flight inference guard.
- Frame logs should expose `preprocess`, `inference`, `postprocess`, and `total`
  timing so the next optimization can target measured bottlenecks.
- Current fast runtime work is on branch `codex/fast-ncnn-detector`: the app
  tries NCNN CPU first from `android/app/src/main/assets/ncnn/`, then falls
  back to ONNX NNAPI, ONNX XNNPACK, and ONNX CPU when NCNN is unavailable. The
  selected backend is displayed in logs/details.
- NCNN assets are generated by `tools/convert_onnx_to_ncnn.ps1` with `pnnx`.
  The packaged runtime currently includes `arm64-v8a` for phones and `x86_64`
  for emulator smoke tests.
- When NCNN initializes successfully, the app intentionally avoids creating an
  ONNX Runtime session at startup because ORT session creation crashed on the
  x86_64 emulator during 2026-06-24 smoke testing.
- Current inference capture target is `640x360` while preview remains
  `1920x1080`. The model input is still `640x640`; the lower 16:9 capture stream
  is intended to reduce preprocessing cost before the later direct YUV path.
- NCNN has a separate thread setting: `RealtimePerformanceConfig.NCNN_THREADS`.
  Current experiment value is `4`; ONNX fallback remains on
  `INTRA_OP_THREADS = 2`.
- Startup logs include `Supported inference YUV sizes: ...` so device-specific
  ImageReader size selection can be debugged from copied app logs.
- Preview display and overlay mapping should use aspect-preserving center-crop
  geometry, not independent X/Y stretch. Inference size selection should prefer
  matching preview aspect ratio over choosing a smaller mismatched 4:3 stream.
- Do not apply sensor/display rotation to the `TextureView` preview transform on
  the current phone path; that caused a 90 degree rotated preview. Rotation is
  still applied to the inference `ImageReader` frame before model input.
- The on-screen direction button toggles preview display between `Orig`
  (upright display aspect, no extra preview pixel rotation) and `Rot` (same
  display aspect plus sensor/display preview pixel rotation). Logs should
  include screen size, preview size, inference size, preview display size,
  preview rotation, latest camera frame size, and orientation mode.
- Emulator startup safety: emulator builds/devices should not auto-start the
  camera when the Activity is restored after a virtual-device reboot. The app
  shows a `Cam` button; emulator users tap `Start` to open camera and `Stop` to
  release camera/session/reader/thread. Physical phones still auto-start camera
  by default.
- If the emulator appears frozen, gather `adb shell top` and logcat first. A
  known failure signature is camera server `Can't dequeue next output buffer:
  Connection timed out`, app process in `D` state, high `kswapd0`, and full
  swap. Treat that as emulator memory/camera-buffer pressure, not a normal
  Kotlin UI-thread spin.
- The current preprocessing path still goes through bitmap/JPEG conversion; the
  next likely speedup is direct YUV to `640x640` RGB NCHW tensor conversion.
