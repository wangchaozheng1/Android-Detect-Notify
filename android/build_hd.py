"""Build the 640x640 mixed-precision preset with ONNX 1.18 and ONNX Runtime 1.22."""
from pathlib import Path
import numpy as np
import onnx
import onnxruntime as ort
from onnxruntime.transformers.float16 import convert_float_to_float16


def mixed(model):
    model = convert_float_to_float16(model, keep_io_types=True)
    # The converter can append input casts after their consumers.
    graph = model.graph
    pending = list(graph.node)
    del graph.node[:]
    ready = {t.name for t in graph.initializer} | {t.name for t in graph.input} | {""}
    while pending:
        batch = [n for n in pending if set(n.input) <= ready]
        if not batch:
            raise ValueError("Missing input or graph cycle")
        graph.node.extend(batch)
        ready.update(k for node in batch for k in node.output)
        pending = [n for n in pending if n not in batch]
    onnx.checker.check_model(model)
    return model


def export():
    assets = Path(__file__).resolve().parent / "app/src/main/assets"
    source = assets / "yolov8n.onnx"
    model = mixed(onnx.load(source))
    options = ort.SessionOptions()
    options.intra_op_num_threads = 3
    sessions = [ort.InferenceSession(content, options, providers=["CPUExecutionProvider"])
                for content in (source.read_bytes(), model.SerializeToString())]
    for sample in [np.zeros((1, 3, 640, 640), dtype=np.float32),
                   np.random.default_rng(28).random((1, 3, 640, 640), dtype=np.float32)]:
        a, b = [s.run(None, {"images": sample})[0] for s in sessions]
        if b.shape != a.shape or b.shape != (1, 84, 8400) or not np.isfinite(b).all():
            raise ValueError("Invalid output")
        error = np.abs(a[:, 4:] - b[:, 4:]).max()
        print("max class score change", error)
        if error > 0.02:
            raise ValueError("Class score change exceeded smoke test tolerance")
    onnx.save(model, assets / "hd640.onnx")


if __name__ == "__main__":
    export()
