"""PC check of the per-ayah tajwid notes (docs/ADR/0015): tajweed-v2 on whole-ayah clips of correct recitation, the
same comparison as app/lisan/tajwid/TajwidCheck.kt. Every note printed here is a false one.

    tools/.venv/Scripts/python tools/tajwid_check.py [reciter ...]
"""
import json, os, sys, time
import numpy as np, onnxruntime as ort
from faster_whisper.feature_extractor import FeatureExtractor

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
REF = json.load(open(os.path.join(ROOT, 'shared', 'src', 'commonMain', 'composeResources', 'files', 'tajwid30.json'), encoding='utf-8'))
VOC = REF['phonemes']
MADD = set('اۦۥ')


def align(ref, hyp):
    """For each ref index: the hyp char aligned to it (substitution or match), or None (deleted)."""
    n, m = len(ref), len(hyp)
    d = np.zeros((n + 1, m + 1), np.int32)
    d[:, 0] = np.arange(n + 1); d[0, :] = np.arange(m + 1)
    for i in range(1, n + 1):
        for j in range(1, m + 1):
            d[i, j] = min(d[i - 1, j] + 1, d[i, j - 1] + 1, d[i - 1, j - 1] + (ref[i - 1] != hyp[j - 1]))
    out = [None] * n
    i, j = n, m
    while i > 0 and j > 0:
        if d[i, j] == d[i - 1, j - 1] + (ref[i - 1] != hyp[j - 1]):
            out[i - 1] = hyp[j - 1]; i -= 1; j -= 1
        elif d[i, j] == d[i - 1, j] + 1:
            i -= 1
        else:
            j -= 1
    return out


def notes(ref, rules, hyp):
    a = align(ref, hyp)
    out = []
    for s, e, kind, name, word in rules:
        got = a[s:e]
        if kind == 'madd_long' and sum(1 for c in got if c in MADD) <= 2:
            out.append((word, kind, name))
        elif kind == 'ghunnah' and sum(1 for i, c in enumerate(got) if c == ref[s + i]) < 2:
            out.append((word, kind, name))
        elif kind == 'ikhfa' and not any(c in ('ں', '۾') for c in got):
            out.append((word, kind, name))
        elif kind == 'qalqalah' and 'ڇ' not in got:
            out.append((word, kind, name))
        elif kind == 'ta_marbutah' and got and got[-1] == 'ت':
            out.append((word, kind, name))
    return out


def main():
    reciters = sys.argv[1:] or ['qahtani', 'husary']
    sess = ort.InferenceSession(os.path.join(ROOT, 'public', 'models', 'tajweed-v2', 'model-int8.onnx'), providers=['CPUExecutionProvider'])
    fe = FeatureExtractor(feature_size=80)
    total, by, n, ms = 0, {}, 0, []
    for rc in reciters:
        for a in range(1, 41):
            x = np.fromfile(os.path.join(ROOT, 'public', 'bench-audio', rc, '078%03d.f32' % a), np.float32)
            t0 = time.time()
            mel = fe(x, padding=0)[:, :3000]
            mel = mel[:, :mel.shape[1] & ~1]
            lp = sess.run(None, {'mel': mel[None].astype(np.float32), 'riwaya': np.array([0], np.int64)})[0][0]
            ids = lp.argmax(-1)
            hyp = ''.join(VOC[k] for i, k in enumerate(ids) if k != 0 and (i == 0 or k != ids[i - 1]))
            ms.append((time.time() - t0) * 1000)
            r = REF['ayat'][f'78:{a}']
            ns = notes(r['ph'], r['rules'], hyp)
            n += len(r['rules']); total += len(ns)
            for w, k, name in ns:
                by[k] = by.get(k, 0) + 1
                print(f'{rc} 78:{a} kata {w}: {name} ({k})')
    print(f'catatan palsu {total} dari {n} aturan ({100 * total / max(1, n):.1f}%): {by}; PC {np.median(ms):.0f} ms/ayat')


if __name__ == '__main__':
    main()
