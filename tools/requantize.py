"""Re-quantize the streaming model: int8 MatMul only, Conv kept fp32.

ORT's ConvInteger CPU kernel is unoptimized and took 58% of each step (profile, docs/ADR/0005). Dynamic int8
MatMul + fp32 Conv keeps the size close and runs the convs on MLAS.
    tools/.venv/Scripts/python tools/requantize.py
"""
import os
from onnxruntime.quantization import QuantType, quantize_dynamic

M = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), '.cache', 'models', 'streaming')
quantize_dynamic(os.path.join(M, 'fastconformer_quran_streaming_fp32.onnx'),
                 os.path.join(M, 'fastconformer_quran_streaming_int8mm.onnx'),
                 op_types_to_quantize=['MatMul'], weight_type=QuantType.QInt8, per_channel=False)
print('ok', os.path.getsize(os.path.join(M, 'fastconformer_quran_streaming_int8mm.onnx')) // 2**20, 'MB')
