param([string]$DeviceId, [int]$Seconds = 60)
. "$PSScriptRoot\env.ps1"
if (!$DeviceId) { $DeviceId = adb -d get-serialno }
$pkg = 'ai.onnxruntime.example.objectdetection'
$appPid = adb -s $DeviceId shell pidof -s $pkg
if (!$appPid) { throw '应用未运行' }
$lines = adb -s $DeviceId logcat -d --pid=$appPid ORTObjectDetection:I '*:S'
$rows = @()
foreach ($line in $lines) {
    if ($line -match 'Camera [01] · Preview') { $rows = @() }
    if ($line -match 'mode=(\S+) preview=([\d.]+) fps=([\d.]+) frames=(\d+) elapsedNs=(\d+) objects=(\d+) skipped=(\d+) prep=([\d.]+) inference=([\d.]+) post=([\d.]+) total=([\d.]+)') {
        $rows += [pscustomobject]@{mode=$Matches[1];preview=[double]$Matches[2];fps=[double]$Matches[3];frames=[long]$Matches[4];seconds=[double]$Matches[5]/1e9;objects=$Matches[6];skipped=$Matches[7];prep=[double]$Matches[8];inference=[double]$Matches[9];post=[double]$Matches[10];total=[double]$Matches[11]}
    }
}
$time = 0.0
$data = foreach ($row in ($rows | Select-Object -Skip 3)) {
    $time += $row.seconds
    $row
    if ($time -ge $Seconds) { break }
}
if (!$time) { throw '有效样本不足' }
$data | Export-Csv "$PSScriptRoot\.debug\metrics.csv" -NoTypeInformation
$count = ($data | Measure-Object frames -Sum).Sum
"mode=$($data[0].mode) frames=$count seconds=$time fps=$($count/$time) complete=$($time -ge $Seconds)"
$data | Measure-Object fps,preview,inference,total -Minimum -Maximum -Average | Format-Table Property,Minimum,Average,Maximum
