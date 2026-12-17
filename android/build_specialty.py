"""python build_specialty.py DIR_WITH_DN_ONNX (same environment as build_hd.py)."""
import hashlib
import json
import sys
from pathlib import Path
import numpy as np
import onnx
import onnxruntime as ort
from build_hd import mixed

root = Path(__file__).resolve().parent
docs = root / "docs" if (root / "docs").exists() else root.parent / "docs"
assets = root / "app/src/main/assets"
options = ort.SessionOptions()
options.intra_op_num_threads = 3
options.log_severity_level = 3
def run(model, samples):
    sess = ort.InferenceSession(model.SerializeToString(), options, providers=["CPUExecutionProvider"])
    name = sess.get_inputs()[0].name
    return [sess.run(None, {name: x})[0] for x in samples]

def build(item):
    file = item["file"]
    raw = (Path(sys.argv[1])/file).read_bytes()
    if hashlib.sha256(raw).hexdigest() != item["sha256"]:
        raise ValueError(file)
    src = onnx.load_from_string(raw)
    shape = item["input"]
    samples = [np.zeros(shape,np.float32), np.random.default_rng(42).random(shape,dtype=np.float32)]
    ref = run(src, samples)
    # Android ARM FP16 NHWC MaxPool has no v11 kernel in ORT 1.22.
    if src.opset_import[0].version == 11:
        src = onnx.version_converter.convert_version(src, 12)
        onnx.checker.check_model(src)
    for value, dims in [(src.graph.input[0], shape),(src.graph.output[0],item["output"])]:
        for d, n in zip(value.type.tensor_type.shape.dim, dims):
            d.dim_value = n
    def check(model):
        out = run(model,samples)
        if any(list(a.shape)!=item["output"] or not np.isfinite(a).all() for a in out):
            raise ValueError("shape or finite")
        error=max(float(np.max(np.abs(a[:,4:]-b[:,4:]))) for a,b in zip(ref,out))
        if error > .02:
            raise ValueError(f"class delta {error}")
        return error
    try:
        model = mixed(onnx.load_from_string(src.SerializeToString()))
        error = check(model)
        mode = "FP16"
    except Exception as exc:
        print(file, str(exc)[:200],flush=True)
        model, mode = src, "FP32"
        error = check(model)
    meta = {p.key:p.value for p in model.metadata_props}
    meta.update(source_sha256=item["sha256"], dn_precision=mode, source_revision=item["revision"])
    onnx.helper.set_model_props(model,meta)
    data = model.SerializeToString()
    name = file.replace("dn-", "opt-")
    (assets/name).write_bytes(data)
    print(name, mode, len(data), error,flush=True)
    return dict(file=name, precision=mode, size=len(data), sha256=hashlib.sha256(data).hexdigest(),
                max_score_delta=error, input=shape, output=item['output'], original=file)

if __name__ == "__main__":
    rows = [build(x) for x in json.loads((docs/"catalog.json").read_text(encoding="utf-8-sig"))]
    (assets/"specialty.json").write_text(json.dumps(rows,indent=2)+"\n",encoding="utf-8")
