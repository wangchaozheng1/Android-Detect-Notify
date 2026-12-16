"""Rebuild portrait variants of the bundled YOLOv8n export with onnx 1.18."""
from pathlib import Path
import numpy as np
import onnx
import onnxruntime as ort
from onnx import numpy_helper as nh


def export(name, w, h):
    assets = Path("app/src/main/assets")
    model = onnx.load(assets / "yolov8n.onnx")
    graph = model.graph
    grids, strides = [], []
    for stride in (8, 16, 32):
        y, x = np.indices((h // stride, w // stride), dtype=np.float32)
        grids.append(np.stack((x, y)).reshape(2, -1) + .5)
        strides.append(np.full(x.size, stride, dtype=np.float32))
    anchors = np.concatenate(grids, 1)[None]
    n = anchors.shape[-1]
    for tensor in graph.initializer:
        data = nh.to_array(tensor)
        if data.shape == (1, 2, 8400):
            data = anchors
        elif data.shape == (1, 8400):
            data = np.concatenate(strides)[None]
        elif data.dtype == np.int64 and 8400 in data:
            data = np.where(data == 8400, n, data)
        else:
            continue
        tensor.CopyFrom(nh.from_array(data, tensor.name))
    del graph.value_info[:]
    dims = graph.input[0].type.tensor_type.shape.dim
    dims[2].dim_value, dims[3].dim_value = h, w
    graph.output[0].type.tensor_type.shape.dim[2].dim_value = n
    for item in model.metadata_props:
        if item.key == "imgsz":
            item.value = str([h, w])
    onnx.checker.check_model(model, full_check=True)
    path = assets / name
    onnx.save(model, path)
    session = ort.InferenceSession(str(path), providers=["CPUExecutionProvider"])
    output = session.run(None, {"images": np.zeros((1, 3, h, w), np.float32)})[0]
    assert output.shape == (1, 84, n) and np.isfinite(output).all()
    print(path, output.shape)


if __name__ == "__main__":
    export("swift.onnx", 128, 256)
    export("lite.onnx", 96, 192)
