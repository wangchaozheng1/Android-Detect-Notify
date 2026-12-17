"""Export this repository's YOLOv8n to NHWC LiteRT, preserving all learned convolutions.
Requires onnx, numpy, flatbuffers, tflite==2.18.0. Use verify_gpu.py before shipping.
"""
from pathlib import Path
import flatbuffers
import numpy as np
import onnx
from onnx import numpy_helper
import tflite as t

assets = Path(__file__).resolve().parent / "app/src/main/assets"
import sys
eco = "--eco" in sys.argv
g = onnx.shape_inference.infer_shapes(onnx.load(assets / ("swift.onnx" if eco else "yolov8n.onnx"))).graph
weights = {x.name: numpy_helper.to_array(x) for x in g.initializer}
shapes = {v.name: [d.dim_value for d in v.type.tensor_type.shape.dim]
          for v in [*g.input, *g.value_info]}
b = flatbuffers.Builder(16000000)
tensors, ops, codes, buffers = [], [], {}, []
ids = {}


def table(kind, **fields):
    getattr(t, kind + "Start")(b)
    for k, v in fields.items():
        getattr(t, kind + "Add" + k)(b, v)
    return getattr(t, kind + "End")(b)


def ints(a):
    return b.CreateNumpyVector(np.asarray(a, dtype=np.int32))


def offsets(items):
    b.StartVector(4, len(items), 4)
    for item in reversed(items):
        b.PrependUOffsetTRelative(item)
    return b.EndVector()


def tensor(name, shape=None, data=None):
    if name in ids:
        return ids[name]
    index = 0
    dtype = t.TensorType.FLOAT32
    if data is not None:
        index = len(buffers)
        if data.dtype == np.int32:
            dtype = t.TensorType.INT32
        else:
            assert data.dtype == np.float32
        shape = data.shape
        buffers.append(table("Buffer", Data=b.CreateByteVector(data.tobytes())))
    if shape is None:
        n, c, h, w = shapes[name]
        shape = (n, h, w, c)
    ids[name] = len(tensors)
    tensors.append(table("Tensor", Name=b.CreateString(name), Shape=ints(shape), Type=dtype, Buffer=index))
    return ids[name]


def op(kind, ins, outs, opts=None, **kwargs):
    code = getattr(t.BuiltinOperator, kind)
    if kind not in codes:
        codes[kind] = table("OperatorCode", BuiltinCode=code, DeprecatedBuiltinCode=min(code, 127), Version=1)
    options = {}
    if opts:
        options = dict(BuiltinOptionsType=getattr(t.BuiltinOptions, opts),
                       BuiltinOptions=table(opts, **kwargs))
    ops.append(table("Operator", OpcodeIndex=list(codes).index(kind),
                     Inputs=ints(ins), Outputs=ints(outs), **options))


buffers.append(table("Buffer"))
source = tensor("images")
for node in g.node:
    if node.op_type == "Reshape" or "/model.22/dfl/" in node.name:
        continue
    if node.name in ("/model.22/Concat", "/model.22/Concat_1", "/model.22/Sigmoid"):
        continue
    if node.name == "/model.22/Slice":
        break
    a = {i.name: onnx.helper.get_attribute_value(i) for i in node.attribute}
    kind, x = node.op_type, node.input[0]
    src = ids[x]
    out = [tensor(y) for y in node.output]
    if kind == "Conv":
        kernel = weights[node.input[1]].transpose(0, 2, 3, 1)
        bias = weights[node.input[2]]
        stride = a["strides"][0]
        assert a["strides"] == [stride]*2 and a["group"] == 1 and a["dilations"] == [1, 1]
        pad = a["pads"][0]
        assert a["pads"] == [pad]*4 and kernel.shape[1:3] == (2*pad+1,)*2
        # TF SAME would shift the sampling grid by one pixel on even inputs.
        if stride == 2:
            n, c, h, w = shapes[x]
            padded = tensor(node.name + "_pad", [n, h+2*pad, w+2*pad, c])
            pads = tensor(node.name + "_padding", data=np.array([[0,0],[pad,pad],[pad,pad],[0,0]], np.int32))
            op("PAD", [src, pads], [padded], "PadOptions")
            src = padded
        op("CONV_2D", [src, tensor(node.input[1], data=kernel), tensor(node.input[2], data=bias)],
           out, "Conv2DOptions", StrideH=stride, StrideW=stride,
           Padding=t.Padding.VALID if stride == 2 else t.Padding.SAME)
    elif kind == "Split":
        assert a["axis"] == 1 and len(out) == 2
        axis = tensor("channel_axis", data=np.array(3, np.int32))
        op("SPLIT", [axis, src], out, "SplitOptions", NumSplits=2)
    elif kind == "Resize":
        assert a["mode"] == b"nearest" and a["nearest_mode"] == b"floor"
        target = tensor(node.name + "_size", data=np.array(shapes[node.output[0]][2:], np.int32))
        op("RESIZE_NEAREST_NEIGHBOR", [src, target], out, "ResizeNearestNeighborOptions")
    elif kind == "MaxPool":
        assert a["kernel_shape"] == [5,5] and a["strides"] == [1,1]
        op("MAX_POOL_2D", [src], out, "Pool2DOptions", StrideH=1, StrideW=1,
           FilterHeight=5, FilterWidth=5, Padding=t.Padding.SAME)
    elif kind == "Sigmoid":
        op("LOGISTIC", [src], out)
    elif kind == "Concat":
        assert a["axis"] == 1
        op("CONCATENATION", [ids[i] for i in node.input], out, "ConcatenationOptions", Axis=3)
    elif kind in ("Mul", "Add"):
        op(kind.upper(), [ids[i] for i in node.input], out, kind + "Options")
    else:
        raise ValueError(node.name)

heads = [ids[f"/model.22/cv{branch}.{i}/cv{branch}.{i}.2/Conv_output_0"]
         for i in range(3) for branch in (2, 3)]
graph = table("SubGraph", Tensors=offsets(tensors), Inputs=ints([source]), Outputs=ints(heads),
              Operators=offsets(ops), Name=b.CreateString("YOLOv8n"))
model = table("Model", Version=3, OperatorCodes=offsets(list(codes.values())),
              Subgraphs=offsets([graph]), Buffers=offsets(buffers))
b.Finish(model, file_identifier=b"TFL3")
(assets / ("gpu_swift.tflite" if eco else "gpu640.tflite")).write_bytes(b.Output())
print(len(ops), "operators")
