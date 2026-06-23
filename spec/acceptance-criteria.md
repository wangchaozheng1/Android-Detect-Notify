# Android ONNX 实时推理软件验收标准

状态：草案。本文定义功能进入“可验收”状态所需满足的量化标准和证据要求。

## 适用范围

本标准适用于 `spec/realtime-onnx-android.md` 描述的 Android ONNX 实时推理软件，重点验收：

- 全屏相机预览和检测框 overlay 分离。
- `640x640` 推理输入链路。
- 模型和相机详细信息面板。
- class 列表和日志复制。
- 构建、运行、性能、稳定性和可观测性。

## 证据规则

没有证据不得声明测试通过。每次验收必须提交一份测试报告，报告中每个验收项都必须包含：

- 结果：`PASS`、`FAIL` 或 `N/A`。
- 实测数字：例如 FPS、耗时、分辨率、内存、行数、文件大小。
- 证据路径或摘录：命令输出、截图、录屏、Logcat、应用内复制日志、性能 CSV 或测试代码输出。
- 测试环境：设备型号、Android 版本、屏幕分辨率、摄像头、APK 版本、模型文件、模型 hash、ONNX Runtime 版本、测试时间。
- 模拟器测试允许使用宿主机摄像头或 OBS/虚拟摄像头播放的 mp4 作为 camera 输入；报告中必须记录 AVD 名称、emulator 版本、camera 参数和视频源文件名。

一次验收只有在所有 P0 项为 `PASS` 时才算通过。P1 项允许在报告中记录为 `FAIL`，但必须说明风险和后续处理计划。

推荐证据目录：

```text
artifacts/acceptance/YYYY-MM-DD_HHMM/
├── report.md
├── build-output.txt
├── unit-test-output.txt
├── install-output.txt
├── device-info.txt
├── runtime-logcat.txt
├── app-copied-log.txt
├── screenshots/
├── videos/
└── metrics.csv
```

大体积录屏和日志默认不提交到仓库，除非用户明确要求。

## 验收环境记录

每次验收报告必须记录以下字段，缺一项则验收无效：

| 字段 | 要求 |
| --- | --- |
| 设备型号 | 非空，例如 `Pixel 6`、`Mi 12`、工业板型号 |
| Android 版本 | 非空，且必须 `>= 7.0`，因为项目 `minSdk 24` |
| 屏幕分辨率 | 非空，例如 `1080x2400` |
| 摄像头 | cameraId、前/后置、预览分辨率 |
| APK | build variant、versionName、versionCode、生成时间 |
| 代码版本 | 当前工作区说明；如果有 git 仓库，记录 commit SHA |
| 模型 | 文件名、字节大小、SHA-256 |
| 类别文件 | 文件名、行数、SHA-256 |
| ONNX Runtime | 应用内显示的 ORT 版本，必须非空 |
| 测试人和时间 | 非空 |

## P0 构建验收

| ID | 标准 | 通过条件 | 必须证据 |
| --- | --- | --- | --- |
| B-01 | Debug APK 可构建 | `.\gradlew.bat :app:assembleDebug` exit code = `0` | 完整命令输出；APK 路径；APK 文件大小 `> 0` |
| B-02 | 单元测试通过 | `.\gradlew.bat :app:testDebugUnitTest` exit code = `0`，失败数 = `0` | 完整命令输出 |
| B-03 | APK 可安装 | `adb install -r app-debug.apk` exit code = `0` 或 Android Studio 安装成功 | 安装输出或安装成功截图 |
| B-04 | 应用可启动 | 安装后 `5s` 内进入主界面，无崩溃 | 启动录屏或截图；Logcat 无 `FATAL EXCEPTION` |

## P0 预览与推理解耦验收

| ID | 标准 | 通过条件 | 必须证据 |
| --- | --- | --- | --- |
| R-01 | 主界面尽量全屏 | 预览 View 宽度 `>= 95%` 屏幕宽度，高度 `>= 95%` 屏幕高度；默认日志面板不展开 | UI 截图；屏幕尺寸和 View 尺寸日志 |
| R-02 | 预览不等待推理 | 连续运行 `60s`，预览平均 FPS `>= 24`，P95 frame interval `<= 80ms` | metrics.csv；应用内 FPS 截图或日志 |
| R-03 | 推理输入固定尺寸 | 设置面板显示推理输入为 `640x640`；实际输入 tensor 或 resize 输出尺寸为 `640x640` | 设置面板截图；调试日志 |
| R-04 | 推理任务不堆积 | 运行 `60s`，同时 in-flight 推理任务最大值 `<= 1`，推理队列长度最大值 `<= 1` | 运行日志或 metrics.csv |
| R-05 | 框按推理结果更新 | 人为或自然推理慢于预览时，预览继续刷新；overlay 更新次数等于成功推理结果数，误差 `0` | metrics.csv 中 `preview_frames`、`inference_success`、`overlay_updates`；录屏 |
| R-06 | 过载帧可观测 | 推理慢于采集时 dropped frame 计数增加，且应用不卡死 | 截图或日志显示 dropped frames |

## P0 检测框坐标验收

| ID | 标准 | 通过条件 | 必须证据 |
| --- | --- | --- | --- |
| C-01 | 坐标映射包含 letterbox 参数 | 日志或调试面板显示 scale、padding、preview crop/offset、orientation 中至少 4 项 | 设置面板截图或日志 |
| C-02 | 框不明显错位 | 使用包含至少 `3` 个可检测目标的固定测试场景，人工复核目标框中心误差 `<= 5%` 预览短边 | 截图标注；复核说明 |
| C-03 | 框不越界 | 连续 `100` 次 overlay 更新中，绘制框坐标被裁剪在预览 View 内，越界未裁剪次数 = `0` | metrics.csv 或日志 |
| C-04 | 旋转后仍对齐 | 横竖屏各运行 `30s`，框方向正确，人工复核中心误差 `<= 5%` 预览短边 | 横屏和竖屏截图或录屏 |

## P0 设置面板验收

| ID | 标准 | 通过条件 | 必须证据 |
| --- | --- | --- | --- |
| S-01 | 设置入口可用 | 点击设置按钮后 `300ms` 内打开面板 | 录屏或自动化测试时间日志 |
| S-02 | 模型信息完整 | 面板显示模型文件名、字节大小、SHA-256 前 `8` 位、ORT 版本、输入名、输出名、输入 shape/type、输出 shape/type、推理输入尺寸 | 面板截图；复制出的模型信息文本 |
| S-03 | ONNX 版本信息可解释 | 若能读取 ONNX IR/opset，则显示具体数字；否则显示 `未提供` 并提示由 `model_info.json` 维护 | 面板截图 |
| S-04 | 摄像头状态完整 | 面板显示权限状态、cameraId、前/后置、预览分辨率、推理帧尺寸、sensor orientation、session 状态、最近帧时间、dropped frames | 面板截图 |
| S-05 | class 列表可查看 | class 行数等于 ONNX metadata 解析出的类别数；metadata 缺失时等于 `classes.txt` 非空行数；当前默认模型应为 `80` 行 | 面板截图；metadata/classes 行数统计 |
| S-06 | class 列表可复制 | 复制后剪贴板行数等于 class 行数，首行和末行与 ONNX metadata 或 `classes.txt` fallback 一致 | 剪贴板内容摘录 |
| S-07 | 日志可复制 | 复制日志后至少包含最近 `20` 条日志；日志为空时复制结果明确显示为空 | 剪贴板内容摘录 |
| S-08 | 日志可清空 | 点击清空后 `1s` 内 UI 日志行数 = `0` 或只保留一条“已清空”提示 | 录屏或截图 |

## P0 稳定性验收

| ID | 标准 | 通过条件 | 必须证据 |
| --- | --- | --- | --- |
| T-01 | 连续运行稳定 | 真机或模拟器连续运行 `10min`，崩溃数 = `0`，ANR 数 = `0` | 录屏片段；Logcat；运行开始/结束截图 |
| T-02 | 内存增长受控 | 从第 `2min` 到第 `10min`，应用 PSS 增长 `<= 100MB` | `adb shell dumpsys meminfo <package>` 两次输出 |
| T-03 | 生命周期恢复 | Home/返回应用循环 `10` 次，相机恢复成功次数 = `10`，每次恢复耗时 `<= 2s` | 录屏或自动化日志 |
| T-04 | 权限拒绝可处理 | 拒绝相机权限后 `1s` 内显示可读提示，崩溃数 = `0` | 录屏；Logcat |
| T-05 | 推理失败可恢复 | 使用错误模型或模拟推理异常时，应用记录错误并继续响应；崩溃数 = `0` | Logcat；应用内日志 |

## P1 性能目标

P1 是目标性能，不阻塞早期原型验收，但进入可发布版本前必须达成。

| ID | 标准 | 目标值 | 必须证据 |
| --- | --- | --- | --- |
| P-01 | 推理 FPS | 默认模型、`640x640` 输入，连续 `60s` 平均推理 FPS `>= 5` | metrics.csv |
| P-02 | 推理延迟 | 连续 `60s`，平均推理耗时 `<= 180ms`，P95 `<= 350ms` | metrics.csv |
| P-03 | UI 响应 | 打开/关闭设置面板、复制日志、清空日志，单次操作响应 `<= 300ms` | 自动化日志或录屏 |
| P-04 | 日志容量 | 应用内日志最多保留最近 `200` 行，超过后丢弃最旧日志 | 日志行数统计 |
| P-05 | 包体积记录 | Debug APK 文件大小必须记录；Release 阶段另设上限 | APK 文件大小 |

## 测试报告模板

```markdown
# 验收报告

## 环境

- 设备型号：
- Android 版本：
- 屏幕分辨率：
- cameraId / 摄像头：
- APK 路径：
- 代码版本：
- 模型文件 / SHA-256：
- classes 文件 / 行数 / SHA-256：
- ONNX Runtime 版本：
- 测试人：
- 测试时间：

## 结果汇总

- P0 总数：
- P0 PASS：
- P0 FAIL：
- P1 PASS：
- P1 FAIL：
- 结论：PASS / FAIL

## 证据索引

- build-output：
- unit-test-output：
- install-output：
- device-info：
- metrics：
- logcat：
- app-copied-log：
- screenshots：
- videos：

## 验收项

| ID | 结果 | 实测数字 | 证据 | 备注 |
| --- | --- | --- | --- | --- |
| B-01 |  |  |  |  |
| B-02 |  |  |  |  |
| R-01 |  |  |  |  |
| R-02 |  |  |  |  |
```

## 通过声明格式

最终回复或验收报告中不得只写“测试通过”。必须使用下面的格式：

```text
验收结论：PASS
依据：
- B-01 assembleDebug exit code 0，APK 14234567 bytes，证据 artifacts/.../build-output.txt
- B-02 testDebugUnitTest exit code 0，失败数 0，证据 artifacts/.../unit-test-output.txt
- R-02 预览平均 FPS 28.6，P95 frame interval 63ms，证据 artifacts/.../metrics.csv
- T-01 连续运行 10min，崩溃 0，ANR 0，证据 artifacts/.../runtime-logcat.txt
```
