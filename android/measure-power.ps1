param(
    [Parameter(Mandatory=$true)][string]$DeviceId,
    [ValidateSet('Start','Read')][string]$Action='Read',
    [string]$Output="$PSScriptRoot\.debug\power.csv"
)
$ErrorActionPreference = 'Stop'
$pkg = 'ai.onnxruntime.example.objectdetection.motionlab'
if ($DeviceId -like 'emulator-*') { throw 'Battery measurements require physical hardware' }
if ((adb -s $DeviceId get-state) -ne 'device') { throw 'Connect and authorize the phone first' }
if ($Action -eq 'Start') {
    if ((adb -s $DeviceId shell pidof -s $pkg)) { throw 'Lab is already running. Check its state before starting another test.' }
    adb -s $DeviceId shell run-as $pkg mkdir -p files
    if ($LASTEXITCODE) { throw 'Install the isolated motionLab debug APK first' }
    adb -s $DeviceId shell run-as $pkg touch files/power.start
    if ($LASTEXITCODE) { throw 'Lab marker failed' }
    adb -s $DeviceId shell am start -W -n "$pkg/ai.onnxruntime.example.objectdetection.MainActivity"
    if ($LASTEXITCODE) { throw 'Start failed' }
    'Wait for the on-screen prompt, unplug all power and leave the phone stationary for about eight minutes.'
} else {
    $rows = adb -s $DeviceId shell run-as $pkg cat files/power.csv
    if ($LASTEXITCODE -or $rows.Count -lt 2 -or $rows[0] -notlike 'block,mode,ms,currentUa,*') { throw 'No power data' }
    $dir = Split-Path -Parent ([IO.Path]::GetFullPath($Output))
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    $rows | Set-Content -LiteralPath $Output -Encoding utf8
    "Saved $($rows.Count-1) samples to $Output"
    if ($rows.Count -ne 371) { throw 'Partial trial. Do not pool incomplete results.' }
}
