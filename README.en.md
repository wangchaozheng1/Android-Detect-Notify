# Android Detect & Notify

[简体中文](README.md) · [English](README.en.md) · [Русский](README.ru.md)

[**Download APK · v1.9.1**](https://github.com/wangchaozheng1/Android-Detect-Notify/releases/download/v1.9.1/DetectNotify.apk) · [Release notes and SHA-256](https://github.com/wangchaozheng1/Android-Detect-Notify/releases/tag/v1.9.1) · [Model downloads and credits](docs/models.md)

**Choose what your phone watches for and who gets notified.** Watch the food bowl for a cat, count bottles on a packing table or follow a fishing float. Camera frames stay on the phone. A second phone can receive text alerts via Feishu or SMS.

**Android 7+ · Kotlin · Jetpack Compose · CameraX · ONNX Runtime · LiteRT**

## v1.9.1 · Motion gate

- **Settings → Camera → Motion gate** checks 64×64 grayscale frames at 1 or 2 FPS while idle. Motion resumes inference for at least five seconds. Start at 20% changed area or try 5% for small targets. Camera capture continues. Float tracking bypasses the gate.
- Paint an 8×8 **Mask** per camera. **Blackout** dims the screen while keeping the app in front. Double-tap to restore.
- Swipe between Simple and All settings. Both have five tabs. Choose shortcuts under **All settings → Scenes → Home buttons**. Settings stays visible.

## First detection

1. Install the APK and allow camera access. In **Settings → Scenes → Language**, choose System default, 简体中文, English or Русский. The setting takes effect immediately and survives restarts. Unsupported system languages fall back to English.
2. Open **Scenes → Change scene**. Try **Door visitor** with your own entrance in view. Save and return. Check the scene name and FPS in the preview.
3. In **All settings → Alerts**, select a class and optionally rename it for messages. For example, keep the model class `person` and report “Visitor”. Adjust the center zone, minimum count and consecutive frames. Existing names, class IDs and past events keep their original text.
4. Test a local banner first. Allow notifications and heads-up banners for **Object and bite alerts**. Enable **Camera → Monitor in background** while the app is visible. The ongoing notification lets you stop monitoring.

For fishing, secure the phone, select **Fishing float** and tap the tip in preview. Adjust movement sensitivity under Detection. Waves, reflections and camera movement can cause false alerts. The underwater fish model is a separate detector.

## Speed and battery

| General mode | Camera FPS | Detection FPS | Estimated power |
| --- | ---: | ---: | ---: |
| Eco GPU · 10 FPS | 10.02 | 5.03 | 0.713 W |
| Eco GPU · 15 FPS | 15.04 | 7.51 | 0.906 W |
| Balanced GPU | 30.07 | 30.08 | 2.204 W |
| Accuracy GPU32 | 30.07 | 30.07 | 3.104 W |

Measured on an unplugged iQOO Neo10, front camera, 30% brightness, 72 seconds per mode, no detections. Results vary. [Method and CPU comparison](docs/power.md) · [Raw data](docs/benchmarks/power18.csv)

## Notify another phone

1. In Feishu desktop, open the destination group. Go to **… → Group settings → Bots → Add bot → Custom bot**. Ask the group owner if this option is unavailable.
2. Name the bot. In security settings add the exact keyword `ONNX 视觉` with one ASCII space. The prefix stays the same in every language. Signed webhooks are unsupported. Keep any mandatory security requirements in place.
3. Copy the complete webhook URL. Keep it private. In **All settings → Alerts**, enable alerts and **Send to Feishu group**, paste the URL and save. Join that group on the receiving phone and unmute it. Trigger a real detection to test delivery.
4. Optional SMS requires an active SIM and Phone and SMS permissions. Check the sending slot and recipient before saving. Only 11-digit mainland China mobile numbers are supported. Carrier charges may apply.

For a continuous match in the background, banners and Feishu repeat at the configured interval. SMS sends once per continuous event. Recheck delivery settings after switching scenes or models.

## Models and accessories

The APK includes 13 [specialized detectors](docs/models.md) with source and license information. Choose them under Scenes. For your own detector, open **Models → Import ONNX / ORT** or share a trusted file from another app. Supported inputs are single-output raw YOLO, Float32 NCHW, up to 64 MiB. Embedded `names` are preferred. Check inferred classes before enabling alerts. ONNX optimization and output comparison run locally. You can export an optimized copy or ORT.

USB simulation supports one foreground action at a time. Physical hardware is unverified. Never wire a motor directly to a phone. [DN1 protocol](docs/motion.md)

## Build on Windows

Use a JDK 17+ and Android SDK command-line tools. Copy the environment template only on first setup.

```powershell
Set-Location android
Copy-Item env.example.ps1 env.ps1
# Set the three paths in env.ps1 before continuing
. .\env.ps1
sdkmanager --licenses
sdkmanager "platform-tools" "platforms;android-35" "build-tools;34.0.0"
.\gradlew.bat assembleDebug --stacktrace
.\gradlew.bat testDebugUnitTest
.\verify-apk.ps1
```

Output: `android/app/build/outputs/apk/debug/app-debug.apk`. After dependencies are cached, add `--offline`. Public releases and debug builds use different signing keys.
