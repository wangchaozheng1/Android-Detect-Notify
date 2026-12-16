param([int]$Port = 5580, [switch]$ShowWindow)
$ErrorActionPreference = 'Stop'
if (Test-Path "$PSScriptRoot/env.ps1") { . "$PSScriptRoot/env.ps1" }
if (!$env:ANDROID_HOME) { throw 'Set ANDROID_HOME first.' }
if ($Port -lt 5554 -or $Port -gt 5682 -or $Port % 2) { throw 'Choose an even emulator port from 5554 to 5682.' }
$env:ANDROID_AVD_HOME = Join-Path $PSScriptRoot '.tools/avd'
$emu = Join-Path $env:ANDROID_HOME 'emulator/emulator.exe'
$avd = Join-Path $env:ANDROID_HOME 'cmdline-tools/latest/bin/avdmanager.bat'
$adb = Join-Path $env:ANDROID_HOME 'platform-tools/adb.exe'
$name = 'OnnxVision35'
$serial = "emulator-$Port"
$logs = Join-Path $PSScriptRoot '.debug'
New-Item -ItemType Directory -Force -Path $env:ANDROID_AVD_HOME,$logs | Out-Null
if (!(Test-Path "$env:ANDROID_AVD_HOME/$name.ini")) {
    'no' | & $avd create avd -n $name -k 'system-images;android-35;default;x86_64' -d pixel_5
    if ($LASTEXITCODE) { throw 'Could not create AVD.' }
}
$devices = & $adb devices
if ($devices -match "^$serial\s") {
    $running = & $adb -s $serial emu avd name
    if (($running | ForEach-Object { $_.Trim() }) -notcontains $name) { throw "Port $Port is occupied." }
} else {
    $params = @('-avd',$name,'-port',$Port,'-no-snapshot','-no-audio','-no-boot-anim',
        '-camera-front','emulated','-camera-back','virtualscene','-gpu','swiftshader_indirect',
        '-memory',3072,'-cores',4)
    if (!$ShowWindow) { $params += '-no-window' }
    $process = Start-Process -FilePath $emu -ArgumentList $params -WindowStyle Hidden -PassThru -RedirectStandardOutput "$logs/emu.log" -RedirectStandardError "$logs/emu.err"
}
for ($i=0; $i -lt 100; $i++) {
    if ((& $adb -s $serial shell getprop sys.boot_completed 2>$null) -eq '1') {
        Write-Host "$serial ready"
        return
    }
    if ($process -and $process.HasExited -and $process.ExitCode -ne 0) { break }
    Start-Sleep -Seconds 3
}
Get-Content "$logs/emu.log","$logs/emu.err" -Tail 12
throw 'Emulator not ready. Check .debug/emu.log and .debug/emu.err.'
