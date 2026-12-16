param([string]$DeviceId, [switch]$Deploy)
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    . .\env.ps1
    $package = 'ai.onnxruntime.example.objectdetection'
    if (!$DeviceId) {
        $DeviceId = adb -d get-serialno
        if ($LASTEXITCODE -or !$DeviceId) { throw '请连接一台已授权的 USB 手机，或用 -DeviceId 指定序列号。' }
    }
    $remote = @(adb -s $DeviceId shell pm path $package)
    if ($LASTEXITCODE -or !$remote.Count) { throw '无法读取应用路径，请检查 USB 连接和应用安装状态。' }
    $path = $remote[0] -replace '^package:', ''
    if ($path -notmatch '^/data/app/[a-zA-Z0-9_=/~.\-]+/base\.apk$') { throw '未找到本项目已安装的 base.apk。' }
    $apk = 'app/build/outputs/apk/debug/app-debug.apk'
    if ($Deploy) {
        .\gradlew.bat assembleDebug --stacktrace --offline
        if ($LASTEXITCODE) { throw '构建失败' }
        .\gradlew.bat testDebugUnitTest --offline
        if ($LASTEXITCODE) { throw '单元测试失败' }
        .\verify-apk.ps1
    }
    $digest = adb -s $DeviceId shell sha256sum $path
    if ($LASTEXITCODE -or $digest -notmatch '^([a-fA-F0-9]{64})\s') { throw '无法核对 APK，已跳过安装。' }
    $installed = $Matches[1]
    if (!(Test-Path $apk)) { Write-Host '没有本地 APK，复用手机版本。' }
    elseif ($installed -eq (Get-FileHash $apk).Hash) { Write-Host 'APK 相同，跳过安装。' }
    elseif (!$Deploy) { Write-Host '本地 APK 与手机不同，直接调试手机版本。' }
    else {
        adb -s $DeviceId install -r $apk
        if ($LASTEXITCODE) { throw '安装未完成，不自动重试。' }
    }
    adb -s $DeviceId shell am start -W -n "$package/.MainActivity"
    if ($LASTEXITCODE) { throw '启动失败' }
    Start-Sleep -Seconds 3
    $appPid = adb -s $DeviceId shell pidof -s $package
    if (!$appPid) { throw '未找到应用进程' }
    adb -s $DeviceId logcat -d --pid=$appPid ORTObjectDetection:I AndroidRuntime:E libc:F '*:S' | Select-Object -Last 5
} finally {
    Pop-Location
}
