"""fp32 -> fp16 for the WebGPU experiment. Inputs/outputs stay float32 so the app code is identical for both.

  tools/.venv/Scripts/python tools/export_fp16.py
"""
import collections, warnings, onnx
warnings.filterwarnings("ignore", module="onnxconverter_common")
from onnxconverter_common import float16

SRC = 'public/models/tajweed-v2/model-fp32.onnx'
DST = 'public/models/tajweed-v2/model-fp16.onnx'

m = onnx.load(SRC)
m16 = float16.convert_float_to_float16(m, keep_io_types=True)
onnx.save(m16, DST)
for path in [SRC, DST, 'public/models/tajweed-v2/model-int8.onnx']:
    ops = collections.Counter(n.op_type for n in onnx.load(path).graph.node)
    print(path, dict(sorted(ops.items())))
