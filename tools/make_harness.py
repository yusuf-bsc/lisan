"""Offline test harness (BRIEF v2 §8): synthetic recitations + model log-probs for the Kotlin HarnessTest.

Recitations are built from the reciter's word-by-word audio (same files as the correction sound) with synthetic
mistakes, plus real EveryAyah Qahtani clips read correctly. Each case is run through the streaming model at 560 ms
(same frontend and re-quantized model as the APK) and the log-probs are stored for the Kotlin session.

    tools/.venv/Scripts/python tools/make_harness.py [n_ayahs=60]
Output: .cache/harness/{cases.json, NNN.bin (float32 [frames][1025])}
Harakat swaps cannot be synthesized from recorded words, so they are not part of the harness.
"""
import io, json, os, random, sys
import av, numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import stream_ref as R

ROOT = R.ROOT
OUT = os.path.join(ROOT, '.cache', 'harness')
WBW = os.path.join(ROOT, 'androidApp', 'src', 'main', 'assets', 'quran', 'wbw')
DATA = os.path.join(ROOT, 'shared', 'src', 'commonMain', 'composeResources', 'files', 'juz30.json')
CHUNK = 8960
rng = random.Random(7)


def load16k(path):
    c = av.open(path)
    rs = av.AudioResampler(format='flt', layout='mono', rate=16000)
    parts = [f.to_ndarray().reshape(-1) for fr in c.decode(audio=0) for f in rs.resample(fr)]
    parts += [f.to_ndarray().reshape(-1) for f in rs.resample(None)]
    return np.concatenate(parts).astype(np.float32)


def main():
    n_ayahs = int(sys.argv[1]) if len(sys.argv) > 1 else 60
    words = [w for w in json.load(open(DATA, encoding='utf-8'))['words'] if w['char_type_name'] == 'word']
    key = lambda w: '%03d_%03d_%03d' % (*map(int, w['verse_key'].split(':')), w['position'])
    ayahs = {}
    for i, w in enumerate(words):
        ayahs.setdefault(w['verse_key'], []).append(i)
    keys = [k for k, v in ayahs.items() if len(v) >= 4]
    rng.shuffle(keys)
    cache = {}

    def audio(i):
        if i not in cache:
            cache[i] = load16k(os.path.join(WBW, key(words[i]) + '.ogg'))
        return cache[i]

    def silence(ms):
        return np.zeros(16 * ms, np.float32)

    def render(seq):
        """seq: list of word indices or ('pause', ms). Returns audio and per-item end times (ms)."""
        out, ends, t = [silence(800)], [], 800
        for it in seq:
            if isinstance(it, tuple):
                out.append(silence(it[1])); t += it[1]; ends.append(None); continue
            gap = rng.randint(40, 140)
            a = audio(it)
            out += [a, silence(gap)]; t += len(a) // 16
            ends.append(t); t += gap
        out.append(silence(1500))
        return np.concatenate(out), ends

    sess = R.session(4, 'fastconformer_quran_streaming_int8mm.onnx')
    os.makedirs(OUT, exist_ok=True)
    cases = []

    def add(kind, rng_words, seq, labels, aud=None, ends=None):
        if aud is None:
            aud, ends = render(seq)
        s = R.Stream(sess)
        lps = []
        n = (len(aud) // CHUNK + 1) * CHUNK
        aud = np.concatenate([aud, np.zeros(n - len(aud), np.float32)])
        for o in range(0, n, CHUNK):
            lp, _ = s.step(aud[o:o + CHUNK])
            lps.append(lp)
        lp = np.concatenate(lps).astype('<f4')
        i = len(cases)
        lp.tofile(os.path.join(OUT, f'{i:03d}.bin'))
        cases.append({'id': i, 'kind': kind, 'range': rng_words, 'frames': int(lp.shape[0]), 'labels': labels,
                      'seq': [x if isinstance(x, int) else -1 for x in seq], 'ends': ends})

    for k in keys[:n_ayahs]:
        ws = ayahs[k]
        nxt = ayahs.get(words[ws[-1] + 1]['verse_key']) if ws[-1] + 1 < len(words) else None
        span = ws + (nxt or [])
        r = [span[0], span[-1]]
        # correct
        add('correct', r, span, {})
        # skipped word in the middle of the first ayah
        j = rng.randint(1, len(ws) - 2)
        add('skip', r, [x for x in span if x != ws[j]], {str(ws[j]): 'skip'})
        # substituted word: a word from elsewhere with a different skeleton
        other = rng.choice([i for i in range(len(words)) if words[i]['norm'] != words[ws[j]]['norm'] and abs(i - ws[j]) > 30])
        add('subst', r, [other if x == ws[j] else x for x in span], {str(ws[j]): 'subst'})
        # repeat 2-6 words back after a breath pause (within §5.5 limits)
        if len(span) >= 6:
            p = rng.randint(3, min(len(span) - 2, 9))
            back = rng.randint(2, min(6, p))
            seq = span[:p] + [('pause', 700)] + span[p - back:]
            add('repeat', r, seq, {})
        # jump: two words of this ayah then an ayah far away (inside the range of the whole surah)
        sura = int(k.split(':')[0])
        sw = [i for i, w in enumerate(words) if int(w['verse_key'].split(':')[0]) == sura]
        far = [a for a in ayahs if int(a.split(':')[0]) == sura and len(ayahs[a]) >= 4 and abs(ayahs[a][0] - ws[0]) > 25]
        if far:
            tgt = ayahs[rng.choice(far)]
            add('jump', [sw[0], sw[-1]], ws[:2] + tgt, {'jump_to': tgt[0], 'expected': ws[2]})
        print(k, len(cases), flush=True)

    # natural recitation, read correctly (EveryAyah Qahtani)
    man = json.load(open(os.path.join(ROOT, 'public', 'bench-audio', 'manifest.json'), encoding='utf-8'))['clips']
    for c in [c for c in man if c['reciter'] == 'qahtani'][:40]:
        vk = f"{c['surah']}:{c['ayah']}"
        if vk not in ayahs:
            continue
        a = np.fromfile(os.path.join(ROOT, 'public', 'bench-audio', c['id'] + '.f32'), np.float32)
        a = np.concatenate([silence(800), a, silence(1500)])
        add('natural', [ayahs[vk][0], ayahs[vk][-1]], ayahs[vk], {}, a, [])

    json.dump(cases, open(os.path.join(OUT, 'cases.json'), 'w'))
    print(len(cases), 'cases ->', OUT)


if __name__ == '__main__':
    main()
