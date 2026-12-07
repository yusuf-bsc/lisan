"""PC check of the per-ayah tajwid notes (docs/ADR/0015): tajweed-v2 on whole-ayah clips of correct recitation, the
same comparison as app/lisan/tajwid/TajwidCheck.kt. Every note printed here is a false one.

    tools/.venv/Scripts/python tools/tajwid_check.py [reciter ...]          (An-Naba 1-40, public/bench-audio)
    tools/.venv/Scripts/python tools/tajwid_check.py --everyayah Husary_64kbps 2 1 30 .cache/packs/juz01/tajwid.json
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


def split(x, max_s=28):
    """Pieces <= max_s seconds cut at the quietest 80 ms of each piece's last third (TajwidCheck.kt splitForModel)."""
    out, a, mx, win = [], 0, max_s * 16000, 1280
    while len(x) - a > mx:
        best, be = a + mx, 1e30
        for s in range(a + mx * 2 // 3, a + mx - win + 1, win):
            e = float((x[s:s + win] ** 2).sum())
            if e < be:
                be, best = e, s + win // 2
        out.append(x[a:best]); a = best
    return out + [x[a:]]


def heard(sess, fe, x):
    text = ''
    for piece in split(x):
        mel = fe(piece, padding=0)
        mel = mel[:, :mel.shape[1] & ~1]
        if mel.shape[1] < 2:
            continue
        lp = sess.run(None, {'mel': mel[None].astype(np.float32), 'riwaya': np.array([0], np.int64)})[0][0]
        ids = lp.argmax(-1)
        text += ''.join(VOC[k] for i, k in enumerate(ids) if k != 0 and (i == 0 or k != ids[i - 1]))
    return text


def everyayah(folder, surah, a, b, ref_path):
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import fetch_juz30 as F, make_harness as H
    ref = json.load(open(ref_path, encoding='utf-8'))
    sess = ort.InferenceSession(os.path.join(ROOT, 'public', 'models', 'tajweed-v2', 'model-int8.onnx'), providers=['CPUExecutionProvider'])
    fe = FeatureExtractor(feature_size=80)
    total, n, by, long_ = 0, 0, {}, 0
    for k in range(a, b + 1):
        p = os.path.join(ROOT, '.cache', 'everyayah', folder, '%03d%03d.mp3' % (surah, k))
        F.get('https://everyayah.com/data/%s/%03d%03d.mp3' % (folder, surah, k), p)
        x = H.load16k(p)
        long_ += len(x) > 28 * 16000
        r = ref['ayat'][f'{surah}:{k}']
        ns = notes(r['ph'], r['rules'], heard(sess, fe, x))
        n += len(r['rules']); total += len(ns)
        for w, kind, name in ns:
            by[kind] = by.get(kind, 0) + 1
            print(f'{folder} {surah}:{k} kata {w}: {name} ({kind}) [{len(x) / 16000:.0f} s]')
    print(f'catatan palsu {total} dari {n} aturan ({100 * total / max(1, n):.1f}%): {by}; ayat > 28 s: {long_}')


def main():
    if sys.argv[1:2] == ['--everyayah']:
        f, s, a, b, ref = sys.argv[2:7]
        return everyayah(f, int(s), int(a), int(b), ref)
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
