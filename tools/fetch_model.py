"""Streaming model bundle -> .cache/models/streaming (sha256-checked) -> re-quantized -> androidApp assets/model.

The APK ships fastconformer_quran_streaming_int8mm.onnx: the official fp32 model re-quantized with int8 MatMul
only (tools/requantize.py, docs/ADR/0005-model-requantize.md).

    tools/.venv/Scripts/python tools/fetch_model.py
"""
import hashlib, os, shutil, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CACHE = os.path.join(ROOT, '.cache', 'models', 'streaming')
OUT = os.path.join(ROOT, 'androidApp', 'src', 'main', 'assets', 'model')
BASE = 'https://huggingface.co/yousifgamalo/quran-asr-onnx/resolve/main/streaming/'
FILES = ['fastconformer_quran_streaming_fp32.onnx', 'streaming_config.json', 'mel_basis_80x257.bin',
         'quran_ctc_tokens.json']
SHIPPED = 'fastconformer_quran_streaming_int8mm.onnx'

os.makedirs(CACHE, exist_ok=True)
os.makedirs(OUT, exist_ok=True)
sums_path = os.path.join(CACHE, 'SHA256SUMS')
if not os.path.exists(sums_path):
    urllib.request.urlretrieve(BASE + 'SHA256SUMS', sums_path)
sums = dict(reversed(l.split()) for l in open(sums_path) if l.strip())
for f in FILES:
    p = os.path.join(CACHE, f)
    if not os.path.exists(p):
        urllib.request.urlretrieve(BASE + f, p + '.part')
        os.replace(p + '.part', p)
    h = hashlib.sha256(open(p, 'rb').read()).hexdigest()
    if h != sums[f]:
        raise SystemExit(f'{f}: sha256 mismatch ({h})')
    if not f.endswith('.onnx'):
        shutil.copy(p, os.path.join(OUT, f))
    print('ok', f)
if not os.path.exists(os.path.join(CACHE, SHIPPED)):
    import subprocess, sys
    subprocess.check_call([sys.executable, os.path.join(ROOT, 'tools', 'requantize.py')])
shutil.copy(os.path.join(CACHE, SHIPPED), os.path.join(OUT, SHIPPED))
for old in os.listdir(OUT):
    if old.endswith('.onnx') and old != SHIPPED:
        os.remove(os.path.join(OUT, old))
print('ok', SHIPPED)
