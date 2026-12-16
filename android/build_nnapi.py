"""ONNX 1.18 + ORT 1.22. Normalize eight equal channel splits and convert to opset 21."""
from pathlib import Path
import numpy as np
import onnx
from onnx import helper, numpy_helper
import onnxruntime as ort


def normalize(model):
    graph = model.graph
    constants = {t.name: t for t in graph.initializer}
    removed = set()
    count = 0
    for node in graph.node:
        if node.op_type != "Split":
            continue
        data, sizes = node.input
        lengths = numpy_helper.to_array(constants[sizes])
        if (len(node.output) != 2 or lengths.shape != (2,) or lengths[0] != lengths[1]
                or lengths[0] <= 0 or dict((a.name, a.i) for a in node.attribute) != {"axis": 1}):
            raise ValueError("Expected an equal channel split: " + node.name)
        del node.input[1:]
        node.attribute.append(helper.make_attribute("num_outputs", len(node.output)))
        removed.add(sizes)
        count += 1
    if count != 8:
        raise ValueError(f"Unexpected graph: {count} Split nodes")
    used = {k for node in graph.node for k in node.input}
    for key in removed - used:
        graph.initializer.remove(constants[key])
    # ORT 1.22 NNAPI caps operator versions at 21. Version 22 only adds
    # type support for Conv/MaxPool here, and these weights are Float32.
    model = onnx.version_converter.convert_version(model, 21)
    onnx.checker.check_model(model, full_check=True)
    return model


if __name__ == "__main__":
    assets = Path(__file__).resolve().parent / "app/src/main/assets"
    src = assets / "yolov8n.onnx"
    fixed = normalize(onnx.load(src))
    options = ort.SessionOptions()
    options.intra_op_num_threads = 3
    options.graph_optimization_level = ort.GraphOptimizationLevel.ORT_DISABLE_ALL
    sessions = [ort.InferenceSession(data, options, providers=["CPUExecutionProvider"])
                for data in [src.read_bytes(), fixed.SerializeToString()]]
    shape = (1, 3, 640, 640)
    for frame in [np.zeros(shape, np.float32), np.random.default_rng(42).random(shape, dtype=np.float32)]:
        a, b = [s.run(None, {"images": frame})[0] for s in sessions]
        np.testing.assert_array_equal(a, b)
        print("Exact match", a.shape)
    onnx.save(fixed, assets / "nnapi640.onnx")
