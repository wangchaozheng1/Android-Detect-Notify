param(
    [string]$ModelPath = "android/app/src/main/assets/yolov8n.onnx",
    [string]$OutputDir = "android/app/src/main/assets/ncnn",
    [string]$InputShape = "[1,3,640,640]f32",
    [string]$PythonExe = ".tmp/venv-tools/Scripts/python.exe"
)

$ErrorActionPreference = "Stop"

$root = Resolve-Path (Join-Path $PSScriptRoot "..")
$model = Resolve-Path (Join-Path $root $ModelPath)
$out = Join-Path $root $OutputDir
$tmp = Join-Path $root ".tmp/ncnn-convert"
$python = Resolve-Path (Join-Path $root $PythonExe)
$pnnx = Join-Path (Split-Path $python) "pnnx.exe"

if (-not (Test-Path $pnnx)) {
    throw "pnnx.exe not found at $pnnx. Create .tmp/venv-tools and install pnnx first."
}

New-Item -ItemType Directory -Force -Path $out | Out-Null
New-Item -ItemType Directory -Force -Path $tmp | Out-Null

$paramOut = Join-Path $tmp "yolov8n.ncnn.param"
$binOut = Join-Path $tmp "yolov8n.ncnn.bin"

& $pnnx $model "inputshape=$InputShape" "ncnnparam=$paramOut" "ncnnbin=$binOut" "fp16=1"
if ($LASTEXITCODE -ne 0) {
    throw "pnnx failed with exit code $LASTEXITCODE"
}

$modelDir = Split-Path $model
$modelBase = [System.IO.Path]::GetFileNameWithoutExtension($model)
@(
    "$modelBase.pnnx.bin",
    "$modelBase.pnnx.onnx",
    "$modelBase.pnnx.param",
    "$modelBase.pnnxsim.onnx",
    "${modelBase}_ncnn.py",
    "${modelBase}_pnnx.py"
) | ForEach-Object {
    $generated = Join-Path $modelDir $_
    if (Test-Path $generated) {
        Remove-Item -LiteralPath $generated -Force
    }
}

Copy-Item -LiteralPath $paramOut -Destination (Join-Path $out "yolov8n.ncnn.param") -Force
Copy-Item -LiteralPath $binOut -Destination (Join-Path $out "yolov8n.ncnn.bin") -Force

@"
model_name=yolov8n
format=ncnn
source_model=../yolov8n.onnx
input_name=in0
output_name=out0
input_size=640
class_count=80
layout=RGB_NCHW_FLOAT32
range=0.0..1.0
converter=pnnx
converter_args=inputshape=$InputShape fp16=1
"@ | Set-Content -Path (Join-Path $out "metadata.txt") -Encoding ASCII

Write-Host "NCNN assets written to $out"
