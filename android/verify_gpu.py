"""Compare all decoded outputs to original YOLOv8n (CPU reference)."""
from pathlib import Path
import numpy as np
import onnxruntime as ort
from ai_edge_litert.interpreter import Interpreter
from PIL import Image, ImageOps
import sys

assets = Path(__file__).resolve().parent / 'app/src/main/assets'
s = ort.InferenceSession(str(assets/'yolov8n.onnx'), providers=['CPUExecutionProvider'])
m = Interpreter(model_content=(assets/'gpu640.tflite').read_bytes(), num_threads=3)
m.allocate_tensors()
def check(x):
    y = s.run(None, {'images': x.transpose(0,3,1,2)})[0][0].T
    m.set_tensor(m.get_input_details()[0]['index'], x)
    m.invoke()
    heads = [m.get_tensor(z['index']) for z in m.get_output_details()]
    decoded = []
    for j, step in enumerate([8,16,32]):
        logits = heads[2*j].reshape(-1,4,16)
        p = np.exp(logits-logits.max(axis=-1,keepdims=True))
        left,top,right,bottom = ((p @ np.arange(16))/p.sum(axis=-1)).T
        a,b = np.indices((640//step,640//step)).reshape(2,-1)+.5
        boxes = np.stack([b+(right-left)*.5,a+(bottom-top)*.5,right+left,bottom+top],axis=1)*step
        decoded.append(np.concatenate([boxes,1/(1+np.exp(-heads[2*j+1].reshape(-1,80)))],axis=1))
    pred = np.concatenate(decoded)
    print('coords', abs(pred[:,:4]-y[:,:4]).max(), 'scores',abs(pred[:,4:]-y[:,4:]).max(), 'max',pred[:,4:].max())
    np.testing.assert_allclose(pred[:,:4],y[:,:4],atol=.05,rtol=0)
    np.testing.assert_allclose(pred[:,4:],y[:,4:],atol=.0005,rtol=0)
check(np.random.default_rng(54).random((1,640,640,3),dtype=np.float32))
for f in sys.argv[1:]:
    check(np.array(ImageOps.pad(Image.open(f).convert("RGB"),(640,640)),dtype=np.float32)[None]/255)
