"""Streaming model bundle -> .cache/models/streaming (sha256-checked) -> androidApp assets/model.

    tools/.venv/Scripts/python tools/fetch_model.py
"""
import hashlib, os, shutil, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CACHE = os.path.join(ROOT, '.cache', 'models', 'streaming')
OUT = os.path.join(ROOT, 'androidApp', 'src', 'main', 'assets', 'model')
BASE = 'https://huggingface.co/yousifgamalo/quran-asr-onnx/resolve/main/streaming/'
FILES = ['fastconformer_quran_streaming_int8.onnx', 'streaming_config.json', 'mel_basis_80x257.bin',
         'quran_ctc_tokens.json']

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
    shutil.copy(p, os.path.join(OUT, f))
    print('ok', f)
