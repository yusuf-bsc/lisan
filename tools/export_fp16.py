"""fp32 -> fp16 for the WebGPU experiment. Inputs/outputs stay float32 so the app code is identical for both.

  tools/.venv/Scripts/python tools/export_fp16.py
"""
import collections, warnings, onnx
from onnx import TensorProto
from onnxconverter_common import float16
warnings.filterwarnings('ignore', module='onnxconverter_common')

SRC = 'public/models/tajweed-v2/model-fp32.onnx'
DST = 'public/models/tajweed-v2/model-fp16.onnx'

m16 = float16.convert_float_to_float16(onnx.load(SRC), keep_io_types=True)
# The converter retypes Cast outputs to fp16 in value_info but leaves to=FLOAT, which ORT rejects at load.
fp16_values = {v.name for v in m16.graph.value_info if v.type.tensor_type.elem_type == TensorProto.FLOAT16}
fixed = 0
for n in m16.graph.node:
    if n.op_type == 'Cast' and n.output[0] in fp16_values:
        for a in n.attribute:
            if a.name == 'to' and a.i == TensorProto.FLOAT:
                a.i = TensorProto.FLOAT16
                fixed += 1
onnx.checker.check_model(m16)
onnx.save(m16, DST)
print('Cast fixed:', fixed)
for path in [SRC, DST, 'public/models/tajweed-v2/model-int8.onnx']:
    ops = collections.Counter(n.op_type for n in onnx.load(path).graph.node)
    print(path, dict(sorted(ops.items())))
