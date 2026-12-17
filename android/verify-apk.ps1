$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$apk = Join-Path $PSScriptRoot 'app/build/outputs/apk/debug/app-debug.apk'
$zip = [IO.Compression.ZipFile]::OpenRead($apk)
try {
    foreach ($name in "yolov8n.onnx","swift.onnx","lite.onnx","hd640.onnx","nnapi640.onnx","gpu640.tflite","gpu_swift.tflite") {
    $model = $zip.GetEntry("assets/$name")
    if (!$model -or $model.Length -ne $model.CompressedLength) { throw 'Missing or compressed model' }
    $stream = $model.Open()
    try { $hash = (Get-FileHash -InputStream $stream).Hash } finally { $stream.Dispose() }
    if ($hash -ne (Get-FileHash "$PSScriptRoot/app/src/main/assets/$name").Hash) { throw 'Model hash mismatch' }
    "$name SHA256 $hash"
    }
    $manifest = Get-Content "$PSScriptRoot/app/src/main/assets/specialty.json" -Raw | ConvertFrom-Json
    if ($manifest.Count -ne 13 -or @($manifest.file | Sort-Object -Unique).Count -ne 13) { throw 'Incomplete catalog' }
    foreach ($item in $manifest) {
        $entry = $zip.GetEntry("assets/$($item.file)")
        if (!$entry -or $entry.Length -ne $item.size -or $entry.Length -ne $entry.CompressedLength) { throw $item.file }
        $stream = $entry.Open()
        try { if ((Get-FileHash -InputStream $stream).Hash -ne $item.sha256) { throw $item.file } }
        finally { $stream.Dispose() }
    }
    "13 specialty assets verified"
    foreach ($lib in 'libonnxruntime.so','libonnxruntime4j_jni.so','libtensorflowlite_gpu_jni.so','libtensorflowlite_jni.so') {
        $entry = $zip.GetEntry("lib/arm64-v8a/$lib")
        if (!$entry.Length) { throw "Missing $lib" }
        "$($entry.FullName) $($entry.Length)"
    }
    Get-Item $apk | Select-Object FullName,Length
} finally { $zip.Dispose() }
