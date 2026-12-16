# 自选识别提醒 · Android Detect & Notify

[**⬇ 直接下载 Android 安装包（v1.2）**](https://github.com/wangchaozheng1/Android-Detect-Notify/releases/download/v1.2/DetectNotify.apk) · [版本说明与 SHA-256](https://github.com/wangchaozheng1/Android-Detect-Notify/releases/tag/v1.2)

**手机识别什么、识别后通知谁，都由你选。** 从内置模型选择类别，或导入自己的 ONNX 模型。 镜头前出现指定目标，或水面的漂尖突然下沉，你可以在本机看到提醒，也可以让另一台手机通过飞书群或短信收到消息。

![Android 7+](https://img.shields.io/badge/Android-7.0%2B-3DDC84) ![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF) ![ONNX Runtime](https://img.shields.io/badge/ONNX_Runtime-1.22.0-1673B1) ![Compose](https://img.shields.io/badge/Compose-Material_3-135849)

[快速体验](#快速体验) · [飞书机器人](#飞书电脑端配置) · [双卡短信](#双卡短信与顶部横幅) · [导入和转换](#本地模型工具) · [编译 APK](#从源码构建) · [模拟器](#没有手机也能调试)

| 切换模型与功耗 | 调整看漂灵敏度 | 选择提醒方式 |
| :---: | :---: | :---: |
| ![模型设置](docs/screens/settings.png) | ![浮漂跟踪](docs/screens/fishing.png) | ![监测提醒](docs/screens/alerts.png) |

*Android 15 模拟器实拍。相机画面在手机上处理。开启飞书或短信后，只对外发送事件文字。*

## 快速体验

1. 下载上方 APK 并安装，或[从源码构建调试版](#从源码构建)。公开版和调试版的签名不同，无法直接互相覆盖。已装调试版的用户请先保留设置和自定义模型，卸载会清除本地数据。首次打开点「启用相机」，授予相机权限。需要横幅或后台监测时也请允许通知。
2. 把水瓶放在镜头前，观察预览中的检测框。点右上角「设置」，选择「目标检测」和「极速」，在提醒中开启监测，搜索并选择 `bottle`。也可以用前摄和 `person` 测试。
3. 先只开「通知栏横幅」，点「测试横幅」检查本机显示。保存并返回预览，把目标移出画面再移回来，连续命中 3 帧后观察提醒。
4. 想离开应用继续监测，勾选「后台持续监测」并保存。按 Home 回桌面，确认常驻通知存在。测试结束可点常驻通知里的停止按钮。
5. 想让另一台手机接收提醒，按下文配置飞书或短信。首次建议将再次提醒间隔设为 30 秒，确认误报率后再调整。

| 场景 | 本机横幅与飞书（按开关） | 短信（需单独授权） |
| --- | --- | --- |
| 在预览页持续看到同一目标 | 首次命中提醒一次 | 首次命中发送一次 |
| 已开后台监测，退到桌面后持续命中 | 每隔 5–120 秒再次提醒，默认 30 秒 | 不随定时提醒重复发送 |
| 目标消失又出现 | 再次连续命中 3 帧，且已过冷却时间 | 同样有冷却，可能再次计费 |

短暂漏检也可能被视为消失。首次调试请关闭短信，避免误发。后台监测是带常驻通知的相机前台服务，退出任务或系统回收服务会中断监测。

## 飞书电脑端配置

监测手机负责发送，另一台手机只需加入目标飞书群并打开群消息通知。**本应用需要的是群自定义机器人的完整 Webhook 地址**。无需创建企业自建应用，也无需填写 App ID、App Secret 或单独的签名密钥。

### 一、在电脑上创建群机器人

1. 打开飞书桌面客户端，进入接收提醒的群聊。建议先建一个只有测试成员的小群。
2. 点右上角「…」打开群设置，找到「群机器人」→「添加机器人」→「自定义机器人」。如果入口不可用，请群主检查群权限或联系组织管理员。
3. 名称填「自选识别提醒 · Android Detect & Notify」，描述可填「相机目标与浮漂提醒」，按界面提示添加机器人。
4. 在安全设置中选择「自定义关键词」，填入 **`ONNX 视觉`**，中间是一个半角空格。为兼容旧版机器人，应用发送的消息仍以 `ONNX 视觉 · ` 开头。若群要求签名校验，当前版本无法接入，请保留群的安全要求。
5. 复制完整 Webhook，确认完成。地址形式如下，尖括号是占位符。若需再查看，回到「群机器人」打开该机器人的设置。

```text
https://open.feishu.cn/open-apis/bot/v2/hook/<你的机器人令牌>
```

[飞书官方图文指南](https://open.feishu.cn/document/client-docs/bot-v3/add-custom-bot?lang=zh-CN) 介绍了添加流程和各种安全选项。启用 IP 白名单时，手机当前网络的公网出口也要符合规则。

### 二、在监测手机上绑定并验证

1. 通过可信方式把完整链接传到监测手机。打开自选识别提醒 → 设置 → 提醒 → 启用监测提醒 → 发送到飞书群。
2. 粘贴到「飞书机器人 Webhook」，检查首尾无空格、没有 Markdown 括号，核对目标类别，保存并返回预览。
3. 让目标进入画面。打开「设置 → 运行记录」核对事件和发送结果，再去群里确认消息。**测试横幅只检查本地显示**，不会向飞书发消息。
4. 若要验证重复提醒，开启后台持续监测，回桌面后让目标保持在镜头内至少两个提醒周期。测试结束关闭监测，避免刷屏。

> Webhook 持有者可能向群里发消息。请勿把链接写进代码、截图或 Issue。若泄露，请在飞书撤销旧地址并更新手机配置。Webhook 和收件号码保存在应用私有偏好中，未额外加密，应用已禁用备份。

| 现象 | 先检查什么 |
| --- | --- |
| 运行记录没有命中 | 模型是否包含目标类别、阈值是否太高、画面中是否连续检测到目标 |
| 命中但发送失败 | 手机网络、完整地址、关键词空格、机器人是否停用、签名或 IP 限制 |
| 群里收到但接收手机没弹窗 | 群免打扰、飞书通知权限、系统横幅和勿扰模式 |
| 回桌面只响一次 | 常驻通知是否还在、再次提醒间隔、运行记录是否仍有后台命中。系统可能合并通知，短信持续命中只发一次 |

## 从源码构建

在 Windows PowerShell 中操作，无需 Android Studio。准备 JDK 21 和 [Android 命令行工具](https://developer.android.com/studio#command-tools)，确认 SDK 下存在 `cmdline-tools\latest\bin\sdkmanager.bat`。以下命令从仓库根目录开始。

```powershell
Set-Location android
Copy-Item env.example.ps1 env.ps1
# 首次执行前将 env.ps1 中的三个目录改为本机实际位置
. .\env.ps1
java -version
$env:ANDROID_HOME
$env:GRADLE_USER_HOME
sdkmanager --version
sdkmanager --licenses
sdkmanager "platform-tools" "platforms;android-35" "build-tools;34.0.0"
adb version
.\gradlew.bat assembleDebug --stacktrace
.\gradlew.bat testDebugUnitTest
.\verify-apk.ps1
```

首次需联网下载 Gradle 和依赖，缓存完整后可加 `--offline`。构建产物为 `android\app\build\outputs\apk\debug\app-debug.apk`。校验脚本核对三份模型的 SHA-256、未压缩打包状态及 arm64-v8a 的 ONNX Runtime 和 JNI 库。

### 没有手机也能调试

以下命令继续在 `android` 目录执行。使用支持硬件虚拟化的 x86_64 Windows 主机。首次创建 Android 15 虚拟设备，镜头使用模拟画面，不调用电脑摄像头。

```powershell
sdkmanager "emulator" "system-images;android-35;default;x86_64"
& "$env:ANDROID_HOME\emulator\emulator.exe" -accel-check
.\start-emulator.ps1 -ShowWindow
$device = 'emulator-5580'
adb -s $device install -r app\build\outputs\apk\debug\app-debug.apk
adb -s $device shell am start -n ai.onnxruntime.example.objectdetection/.MainActivity
adb -s $device logcat ORTObjectDetection:I AndroidRuntime:E '*:S'
```

按 Ctrl+C 结束日志。省略 `-ShowWindow` 可无界面运行。启动日志在 `.debug`，模拟器数据保存在 `.tools/avd`。结束时执行 `adb -s emulator-5580 emu kill`。模拟画面适合检查布局、相机生命周期和后台服务，真实鱼情、双卡发送、厂商悬浮通知与持续帧率需真机验证。

### USB 真机安装

开启 USB 调试并在手机上授权电脑，执行 `adb devices` 获取序列号。将下面的值替换为目标设备。首次安装按手机提示确认，后续只看日志可省去安装。

```powershell
$device = '替换为设备序列号'
adb -s $device install -r app\build\outputs\apk\debug\app-debug.apk
.\debug-usb.ps1 -DeviceId $device
```

## 模型与检测


点“启用相机”后允许本应用使用相机。CameraX 使用 Camera2 后端，优先前摄，缺少前摄时回退到后摄。PreviewView 仅提供预览表面，Compose 绘制检测框和状态。预览与分析共享 ViewPort，裁剪后按相机旋转角校正，前摄镜像。详情页可复制类别和最近 100 条日志。仅在未开启后台监测时，离开预览页才会暂停相机。

使用 onnx02 的 assets/yolov8n.onnx，SHA-256 为 c34872738eebb7c5c426d5f74a0631fe2c4f069229900538053f436804de3359。IR 10，opset 22。images 为 RGB Float32 [1,3,640,640]，黑边等比缩放后除以 255。output0 为 [1,84,8400]，优先读取 names，备用 classes.txt。默认置信度 0.40 和同类 NMS IoU 0.45。旧版 Extensions 示例模型只保存在参考目录。

### 选择模式

在预览右上角点设置，保存后返回。默认前摄、极速、3 线程，性能模式保持亮屏。默认关闭后台监测。开启后进入设置仍持续监测，修改在保存后生效。

- 极速 128×256 和轻量 96×192 沿用精细 640×640 的权重，按步幅 8、16、32 重新构建检测网格。可用 build_models.py 和 onnx 1.18、onnxruntime 1.22、numpy 重新生成。小目标优先尝试精细档。
- 可从手机文件选择器导入可信单文件 .onnx 或 .ort，最大 64 MiB，文件复制到应用私有目录。支持一个静态 Float32 输入 [1,3,H,W]、一个静态 Float32 输出 [1,4+C,N] 或 [1,N,4+C]，也兼容带 objectness 的 5+C。自定义类别需有 names 等元数据。排除分割、姿态、内置 NMS 及动态输入。导入会直接启用，若原目标不在新标签中会关闭提醒。

### 钓鱼看漂

钓鱼看漂模式独立于神经网络。固定机位，点选对比明显的漂尖，在竖直方向匹配颜色块。默认持续上下偏移 4% 或短时消失会产生疑似咬钩事件，需开启提醒才会发出通知。手机晃动、横向漂移、反光和遮挡均可能误报。移动机位或返回预览后请重新点选。

## 复测

运行 .\debug-usb.ps1 复用手机版本。需要更新时使用 .\debug-usb.ps1 -Deploy。冷启动后在前台连续监测至少 65 秒，再执行 .\measure-usb.ps1。脚本跳过头 3 个统计窗口，按实际完成帧数除以累计时长计算吞吐量。分段耗时只取每个窗口末帧，跟踪模式不计入推理指标。

2026-12-16，iQOO Neo10 前摄，极速档 3 线程，1813 帧 / 60.300663363 秒 = 30.066 FPS。各窗口 29.43–30.62 FPS。单次室内结果，不能保证每秒 30 帧或长期温控性能。桌下场景出现 airplane 误报。已有真机反馈确认飞书和短信可达。户外鱼情、持续后台横幅与飞书重复送达仍需真机复测。


## 后台与提醒

在相机与模式中勾选后台持续监测，保存并允许通知，从预览按 Home 返回桌面。首次启用需在前台授予相机与通知权限。常驻通知用于返回画面、停止后台监测。退出任务或系统回收服务将中断监测。再次回到前台仍可使用相机。后台默认关闭，不自动开机启动。实际横幅受系统通知渠道、勿扰及厂商设置影响。

性能档请求 30 FPS，使用用户设置的线程数。低功耗档请求 15 FPS，按时间戳每隔至少 110 毫秒分析一帧，采用单线程，允许自动息屏。不同机型支持的帧率可能不同。低功耗下连续帧告警响应会慢一些。未做耗电量标定。

## 本地模型工具

进入设置的目标检测区域，可从系统文件选择器导入。也可在微信用其他应用打开或分享至自选识别提醒。外部入口要求提供可读的 content URI 和可识别的文件名。若来源应用不支持，请先保存到手机文件。对可信来源的外部文件确认后才会加载，成功后关闭原提醒以便重新核对类别。

先保存要转换的源模型，重新进入设置，选择优化 ONNX 或转 ORT。前者使用基础图优化，后者使用当前设备的完整图优化。两者都保留原文件。转换后以固定输入比对两个模型的输出，验证通过才加入列表。要导出结果，先选新模型并保存，再进入设置点导出当前模型。ORT 优先在本设备使用。图优化不等同于量化，不保证减小文件或提高吞吐量。

## 双卡短信与顶部横幅

设置 → 提醒 → 短信提醒。授权后按卡槽和脱敏号码核对发信卡。仅当恰好一张卡可识别为 189 号段且未保存过发信卡时才会优先选择它。如能读取另一张卡的号码会填入收件人，也可手动输入国内手机号。若运营商未提供号码，请按 SIM 卡槽选择，换卡后再次核对。应用不读取短信内容和通讯录。

保存设置后，触发事件会自动从所选卡向一个号码发送文字短信，可能产生运营商费用。共用提醒间隔，默认 30 秒。选定卡不可用时不回退到默认卡。发送状态可在短信设置查看，运营商接受发送不保证收件方已收到。收件号码存放在本机应用私有偏好中。测试横幅只在本机显示，不触发短信或飞书。

前台横幅显示 5 秒，可以收起。要在桌面或其他应用上方显示系统横幅，请在悬浮通知设置中检查「目标与鱼情提醒」的权限、提示音和勿扰状态。显示样式由系统控制。

## 开发与验证

- [Android 源码](android/app/src/main/java/ai/onnxruntime/example/objectdetection) · [本地单元测试](android/app/src/test) · [当前规格](spec/monitoring.md)
- Kotlin、Material 3、Navigation Compose、ViewModel 和 StateFlow 管理界面。CameraX 提供预览和分析帧，Engine 在后台执行模型与浮漂分析，AlertPolicy 分别判断普通提醒和付费短信。
- Android 15 模拟器回归中，固定输出 person 的临时 ONNX 模型在退到桌面后触发了三次系统通知，间隔约 5 秒。测试未配置外发，测试模型未打包。此验证只确认系统接收到了通知请求。
- 原始模型和标签沿用 onnx02。发布或商用前请核实所用模型及依赖的许可。
