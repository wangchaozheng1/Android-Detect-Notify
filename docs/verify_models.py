"""python -m pip install onnxruntime==1.22.0 numpy
python docs/verify_models.py path/to/downloads
"""
from pathlib import Path
import hashlib
import json
import sys

import numpy as np
import onnxruntime as ort

models = json.loads(Path(__file__).with_name("catalog.json").read_text(encoding="utf-8-sig"))
root = Path(sys.argv[1])
for item in models:
    path = root / item["file"]
    if hashlib.sha256(path.read_bytes()).hexdigest() != item["sha256"]:
        raise ValueError(f"SHA-256 mismatch: {path}")
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = 2
    session = ort.InferenceSession(str(path), opts, providers=["CPUExecutionProvider"])
    inp, = session.get_inputs()
    shape = item["input"]
    for data in (np.zeros(shape, np.float32), np.random.default_rng(42).random(shape, dtype=np.float32)):
        out, = session.run(None, {inp.name: data})
        if (list(out.shape) != item["output"] or out.shape[1] != 4 + len(item["labels"])
                or out.dtype != np.float32 or not np.isfinite(out).all()):
            raise ValueError(f"Unexpected output: {path}")
    print("OK", path.name)
