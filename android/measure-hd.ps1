param(
    [string]$DeviceId,
    [ValidateSet('baseline','candidate','gpu')][string]$Run = 'baseline',
    [ValidateRange(10,600)][int]$Seconds = 60,
    [string]$LogFile,
    [string]$OutputDir = "$PSScriptRoot\.debug\hd"
)
$ErrorActionPreference = 'Stop'
if ($LogFile) {
    $lines = Get-Content -LiteralPath $LogFile
} else {
    . "$PSScriptRoot\env.ps1"
    if (!$DeviceId -or $DeviceId -like 'emulator-*') { throw 'Specify the physical phone with -DeviceId' }
    $package = 'ai.onnxruntime.example.objectdetection.preview'
    $appPid = adb -s $DeviceId shell pidof -s $package
    if ($LASTEXITCODE -or !$appPid) { throw 'Isolated benchmark app is not running' }
    $lines = adb -s $DeviceId logcat -d --pid=$appPid ORTObjectDetection:I '*:S'
    if ($LASTEXITCODE) { throw 'Unable to read benchmark logs' }
}
$deviceKey = if ($LogFile) { 'replay' } else { $DeviceId }
if ($Run -eq 'gpu') {
    if (!$LogFile) { $deviceLog = adb -s $DeviceId logcat -d --pid=$appPid 'tflite:I' '*:S' }
    else { $deviceLog = Get-Content -LiteralPath ($LogFile -replace '\.log$', '-device.log') }
    if (!($lines -match 'Backend: GPU ') -or !($deviceLog -match 'Replacing 216 out of 216') -or
        !($deviceLog -match 'Initialized OpenCL-based API') -or !($deviceLog -match 'Created 1 GPU delegate kernels') -or
        ($lines -match 'Backend: (?!GPU )|FATAL EXCEPTION|分析失败')) { throw 'Missing confirmed OpenCL execution or mixed session' }
}
$model = if ($Run -eq 'candidate') { 'hd640.onnx' } else { 'yolov8n.onnx' }
$camera = ''
$rows = @()
foreach ($line in $lines) {
    if ($line -match 'Camera (\d+) .*Preview (\d+x\d+) .*Analysis (\d+x\d+)') {
        $camera = "$($Matches[1])/$($Matches[2])/$($Matches[3])"
        $rows = @()
    }
    if ($line -match 'mode=(\S+) preview=([\d.]+) fps=([\d.]+) frames=(\d+) elapsedNs=(\d+) objects=(\d+) skipped=(\d+) prep=([\d.]+) inference=([\d.]+) post=([\d.]+) total=([\d.]+)') {
        if ($Matches[1] -ne $model) { $rows = @(); continue }
        $rows += [pscustomobject]@{
            preview=[double]$Matches[2];fps=[double]$Matches[3];frames=[long]$Matches[4]
            seconds=[double]$Matches[5]/1e9;prep=[double]$Matches[8];inference=[double]$Matches[9]
            post=[double]$Matches[10];total=[double]$Matches[11]
        }
    }
}
if (!$camera) { throw 'No camera binding in log. Start a fresh run.' }
$time = 0.0
$data = @(foreach ($row in ($rows | Select-Object -Skip 3)) {
    if ($row.seconds -le 0 -or $row.frames -lt 1) { throw 'Invalid sample' }
    $time += $row.seconds
    $row
    if ($time -ge $Seconds) { break }
})
if ($time -lt $Seconds) { throw "Insufficient 640x640 samples after warm-up: $time / $Seconds s" }
$count = ($data | Measure-Object frames -Sum).Sum
$result = [ordered]@{
    device=$deviceKey;camera=$camera;model=$model;resolution='640x640';duration=$Seconds
    frames=$count;elapsed=$time;fps=($count/$time)
    previewFps=($data | Measure-Object preview -Average).Average
}
if ($Run -eq 'gpu') { $result['model'] = 'gpu640.tflite' }
if ($Run -eq 'candidate') {
    $ref = Get-Content "$OutputDir/baseline.json" -Raw | ConvertFrom-Json
    foreach ($k in 'device','camera','resolution','duration') {
        if ($ref.$k -ne $result[$k]) { throw "Mismatched $k" }
    }
    $result['speedup'] = $result.fps / $ref.fps
    $result['doubled'] = $result.speedup -ge 2
}
New-Item -ItemType Directory -Force -Path $OutputDir | Out-Null
$data | Export-Csv "$OutputDir/$Run.csv"
$result | ConvertTo-Json | Set-Content "$OutputDir/$Run.json"
[pscustomobject]$result
