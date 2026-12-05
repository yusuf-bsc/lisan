"""Independent cross-check of the browser agreement test (src/ml/worker.ts), in Python + onnxruntime CPU.
Same definition: stream = [1.6 s silence | clip | 0.64 s silence], fixed window slid by 160 ms, each window's
frames compared with the full-context argmax, bucketed by right context. Also tries one variant:
padding the window's right edge with 0.4 s of silence (the model was trained on clips that end in silence).

  tools/.venv/Scripts/python tools/agreement_check.py [n_clips]
"""
import json, sys
import numpy as np, onnxruntime as ort
from faster_whisper.feature_extractor import FeatureExtractor

N = int(sys.argv[1]) if len(sys.argv) > 1 else 20
fe = FeatureExtractor(feature_size=80)
so = ort.SessionOptions(); so.intra_op_num_threads = 4
sess = ort.InferenceSession('public/models/tajweed-v2/model-int8.onnx', so, providers=['CPUExecutionProvider'])
man = json.load(open('public/bench-audio/manifest.json', encoding='utf-8'))
PRE, POST, STEP, W = 25600, 10240, 2560, 25600


def ids_of(x):
    mel = fe(x, padding=0)
    mel = mel[:, : min(3000, mel.shape[1] // 2 * 2)]
    return sess.run(None, {'mel': mel[None].astype(np.float32), 'riwaya': np.array([0], np.int64)})[0][0].argmax(-1)


for variant, tail in (('jendela apa adanya', 0), ('jendela + 0,4 s hening di kanan', 6400)):
    agree = np.zeros(9); nb = np.zeros(9)
    for c in man['clips'][:N]:
        x = np.fromfile(f"public/bench-audio/{c['id']}.f32", np.float32)
        s = np.concatenate([np.zeros(PRE, np.float32), x, np.zeros(POST, np.float32)])
        if len(s) > 30 * 16000: continue
        full = ids_of(s)
        f0, f1 = PRE // 320, (PRE + len(x)) // 320
        for E in range(W, len(s) + 1, STEP):
            win = s[E - W:E]
            if tail: win = np.concatenate([win, np.zeros(tail, np.float32)])
            ids = ids_of(win)[: W // 320]  # drop the frames of the appended silence
            n = len(ids)
            for j in range(n):
                a = (E - W) // 320 + j
                if a < f0 or a >= f1 or full[a] == 0: continue
                b = min(8, ((n - 1 - j) * 20) // 80)
                nb[b] += 1; agree[b] += ids[j] == full[a]
    print(variant, '| non-blank sama per konteks kanan (ms):',
          ', '.join(f'{i*80}-{(i+1)*80 if i < 8 else "inf"}: {100*agree[i]/nb[i]:.1f}%' for i in range(9)))
