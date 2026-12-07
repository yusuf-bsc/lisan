"""Offline test harness (BRIEF v2 §8): synthetic recitations + model log-probs for the Kotlin HarnessTest.

Recitations are built from the reciter's word-by-word audio (same files as the correction sound) with synthetic
mistakes, plus real EveryAyah Qahtani clips read correctly. Each case is run through the streaming model at 560 ms
(same frontend and re-quantized model as the APK) and the log-probs are stored for the Kotlin session.

    tools/.venv/Scripts/python tools/make_harness.py [n_ayahs=60]
    tools/.venv/Scripts/python tools/make_harness.py natural   # adds natural repeat cases to an existing set
    tools/.venv/Scripts/python tools/make_harness.py long      # adds two whole-surah sessions
    tools/.venv/Scripts/python tools/make_harness.py intro     # adds isti'adzah/basmalah before the first ayah
Output: .cache/harness/{cases.json, NNN.bin (float32 [frames][1025])}
Harakat swaps cannot be synthesized from recorded words, so they are not part of the harness.
"""
import io, json, os, random, sys
import av, numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import stream_ref as R

ROOT = R.ROOT
# LISAN_CHUNK_MS=160 builds the set for 160 ms graph steps (the app's step on a cool phone) in .cache/harness-160
TICK_MS = int(os.environ.get('LISAN_CHUNK_MS', '560'))
OUT = os.path.join(ROOT, '.cache', 'harness' if TICK_MS == 560 else f'harness-{TICK_MS}')
WBW = os.path.join(ROOT, 'androidApp', 'src', 'main', 'assets', 'quran', 'wbw')
DATA = os.path.join(ROOT, 'shared', 'src', 'commonMain', 'composeResources', 'files', 'juz30.json')
CHUNK = 8960 if TICK_MS == 560 else 2560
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


def case_ids(kinds):
    """Ids for rebuilt cases of [kinds]: their old ids first, then unused ones, so no other case's .bin is overwritten."""
    old = json.load(open(os.path.join(OUT, 'cases.json')))
    top = max(c['id'] for c in old) + 1
    return iter([c['id'] for c in old if c['kind'] in kinds] + list(range(top, top + 1000)))


def ctc_align(lp, toks, blank=1024):
    """Viterbi forced alignment; returns the emitting frame of every token."""
    S = 2 * len(toks) + 1
    lab = [blank if s % 2 == 0 else toks[s // 2] for s in range(S)]
    T = lp.shape[0]
    dp = np.full((T, S), -1e9); bp = np.zeros((T, S), np.int32)
    dp[0, 0] = lp[0, lab[0]]; dp[0, 1] = lp[0, lab[1]]
    for t in range(1, T):
        for s in range(S):
            c = [(dp[t - 1, s], s)]
            if s > 0: c.append((dp[t - 1, s - 1], s - 1))
            if s > 1 and lab[s] != blank and lab[s] != lab[s - 2]: c.append((dp[t - 1, s - 2], s - 2))
            v, b = max(c)
            dp[t, s] = v + lp[t, lab[s]]; bp[t, s] = b
    s = S - 1 if dp[-1, S - 1] > dp[-1, S - 2] else S - 2
    first = [None] * len(toks)
    for t in range(T - 1, -1, -1):
        if s % 2 == 1: first[s // 2] = t
        s = bp[t, s]
    return first


def natural_repeats(n=40):
    """Repeat cases from natural ayah recordings, cut at word boundaries found by CTC forced alignment (§8: repeats
    2-6 words after a breath pause). Synthetic word-clip repeats make the model emit only blanks for the repeated
    stretch, which natural recitation does not (docs/STATUS.md), so these are the repeat cases that count."""
    words = [w for w in json.load(open(DATA, encoding='utf-8'))['words'] if w['char_type_name'] == 'word']
    ayahs = {}
    for i, w in enumerate(words):
        ayahs.setdefault(w['verse_key'], []).append(i)
    man = json.load(open(os.path.join(ROOT, 'public', 'bench-audio', 'manifest.json'), encoding='utf-8'))['clips']
    sess = R.session(4, 'fastconformer_quran_streaming_int8mm.onnx')
    cases = json.load(open(os.path.join(OUT, 'cases.json')))
    ids = case_ids(('repeat_nat', 'pause_nat'))
    cases = [c for c in cases if c['kind'] not in ('repeat_nat', 'pause_nat')]
    r2 = random.Random(11)

    def logprobs(aud):
        s = R.Stream(sess)
        m = (len(aud) // CHUNK + 1) * CHUNK
        aud = np.concatenate([aud, np.zeros(m - len(aud), np.float32)])
        return np.concatenate([s.step(aud[o:o + CHUNK])[0] for o in range(0, m, CHUNK)]), aud

    made = 0
    for c in sorted(man, key=lambda c: (c['surah'], c['ayah'], c['reciter'])):  # both reciters per ayah
        vk = f"{c['surah']}:{c['ayah']}"
        ws = ayahs.get(vk)
        if not ws or len(ws) < 5 or made >= n:
            continue
        a = np.fromfile(os.path.join(ROOT, 'public', 'bench-audio', c['id'] + '.f32'), np.float32)
        lp, _ = logprobs(a)
        toks = [t for w in ws for t in words[w]['tokens']]
        first = ctc_align(lp, toks)
        k, bounds = 0, []   # per word: (first token frame, last token frame)
        for w in ws:
            n_t = len(words[w]['tokens']); bounds.append((first[k], first[k + n_t - 1])); k += n_t
        # cut between words: calibrated on the word-clip cases with known word ends, a word's last token is emitted
        # ~190 ms before it ends and the next word's first token ~450 ms after, so the boundary is ~84 ms before the
        # midpoint of the two frames
        cuts = [0] + [int(((bounds[i][1] + bounds[i + 1][0]) / 2 * 80 - 84) * 16) for i in range(len(ws) - 1)] + [len(a)]
        seg = [a[cuts[i]:cuts[i + 1]] for i in range(len(ws))]
        p = r2.randint(3, len(ws) - 1)
        back = r2.randint(2, min(6, p))
        nxt = ayahs.get(words[ws[-1] + 1]['verse_key'], []) if ws[-1] + 1 < len(words) else []
        # the repeat, and its control: same cuts and breath pause, read straight on (sounds the repeat itself causes =
        # sounds in repeat_nat minus those in its pause_nat pair)
        for kind, order in (('repeat_nat', list(range(p)) + [None] + list(range(p - back, len(ws)))),
                            ('pause_nat', list(range(p)) + [None] + list(range(p, len(ws))))):
            out, ends, t = [np.zeros(16 * 800, np.float32)], [], 800
            for i in order:
                if i is None:
                    out.append(np.zeros(16 * 700, np.float32)); t += 700; ends.append(None); continue
                out.append(seg[i]); t += len(seg[i]) // 16; ends.append(t)
            out.append(np.zeros(16 * 1500, np.float32))
            lp2, _ = logprobs(np.concatenate(out))
            i = next(ids)
            lp2.astype('<f4').tofile(os.path.join(OUT, f'{i:03d}.bin'))
            cases.append({'id': i, 'kind': kind, 'range': [ws[0], (nxt or ws)[-1]], 'frames': int(lp2.shape[0]),
                          'labels': {}, 'seq': [ws[x] if x is not None else -1 for x in order], 'ends': ends, 'clip': c['id']})
        made += 1
        print(vk, c['reciter'], 'p', p, 'back', back, flush=True)
    json.dump(cases, open(os.path.join(OUT, 'cases.json'), 'w'))
    print(made, 'natural repeat cases ->', OUT)


def long_sessions():
    """Whole surah An-Naba read correctly (Qahtani, Husary) with 400 ms between ayat: long-session false alarms and
    false position jumps (a few ayat per case hide them)."""
    words = [w for w in json.load(open(DATA, encoding='utf-8'))['words'] if w['char_type_name'] == 'word']
    sess = R.session(4, 'fastconformer_quran_streaming_int8mm.onnx')
    ids = case_ids(('long',))
    cases = [c for c in json.load(open(os.path.join(OUT, 'cases.json'))) if c['kind'] != 'long']
    for reciter in ('qahtani', 'husary'):
        parts, seq, ends, t = [np.zeros(16 * 1500, np.float32)], [], [], 1500
        for a in range(1, 41):
            x = np.fromfile(os.path.join(ROOT, 'public', 'bench-audio', reciter, '078%03d.f32' % a), np.float32)
            ws = [i for i, w in enumerate(words) if w['verse_key'] == f'78:{a}']
            seq += ws; ends += [None] * (len(ws) - 1) + [t + len(x) // 16]   # only ayah ends are known
            parts += [x, np.zeros(16 * 400, np.float32)]; t += len(x) // 16 + 400
        parts.append(np.zeros(16 * 3000, np.float32))
        aud = np.concatenate(parts)
        s = R.Stream(sess); n = (len(aud) // CHUNK + 1) * CHUNK
        aud = np.concatenate([aud, np.zeros(n - len(aud), np.float32)])
        lp = np.concatenate([s.step(aud[o:o + CHUNK])[0] for o in range(0, n, CHUNK)]).astype('<f4')
        i = next(ids)
        lp.tofile(os.path.join(OUT, f'{i:03d}.bin'))
        r78 = [i for i, w in enumerate(words) if w['verse_key'].startswith('78:')]
        # level per 80 ms frame: the harness derives speech from it as the app does (only ayah ends are known here)
        pcs = aud[:len(aud) // 1280 * 1280].reshape(-1, 1280)
        db = np.round(20 * np.log10(np.sqrt((pcs.astype(np.float64) ** 2).mean(1)) + 1e-9), 1).tolist()
        cases.append({'id': i, 'kind': 'long', 'range': [r78[0], r78[-1]], 'frames': int(lp.shape[0]), 'labels': {},
                      'seq': seq, 'ends': ends, 'clip': reciter + '/078', 'db': db})
        print(reciter, 'long', lp.shape[0], 'frames', flush=True)
    json.dump(cases, open(os.path.join(OUT, 'cases.json'), 'w'))


def intro_cases():
    """Isti'adzah / basmalah (EveryAyah) before the first ayah read: none of it may be judged, the first word neither."""
    words = [w for w in json.load(open(DATA, encoding='utf-8'))['words'] if w['char_type_name'] == 'word']
    ev = os.path.join(ROOT, '.cache', 'everyayah')
    sess = R.session(4, 'fastconformer_quran_streaming_int8mm.onnx')
    ids = case_ids(('intro',))
    cases = [c for c in json.load(open(os.path.join(OUT, 'cases.json'))) if c['kind'] != 'intro']
    for reciter, folder, intro, surah, ayat in (
            ('husary', 'Husary_64kbps', ['audhubillah', 'bismillah'], 78, (1, 2, 3)),
            ('husary', 'Husary_64kbps', ['bismillah'], 100, (1, 2, 3)),
            ('qahtani', 'Khaalid_Abdullaah_al-Qahtaanee_192kbps', ['001001'], 78, (1, 2, 3)),
            ('qahtani', 'Khaalid_Abdullaah_al-Qahtaanee_192kbps', ['001001'], 100, (1, 2, 3))):
        parts = [np.zeros(16 * 800, np.float32)]
        for f in intro:
            parts += [load16k(os.path.join(ev, folder, f + '.mp3')), np.zeros(16 * 400, np.float32)]
        seq = []
        for a in ayat:
            parts += [np.fromfile(os.path.join(ROOT, 'public', 'bench-audio', reciter, '%03d%03d.f32' % (surah, a)), np.float32),
                      np.zeros(16 * 400, np.float32)]
            seq += [i for i, w in enumerate(words) if w['verse_key'] == f'{surah}:{a}']
        parts.append(np.zeros(16 * 1500, np.float32))
        aud = np.concatenate(parts)
        s = R.Stream(sess); n = (len(aud) // CHUNK + 1) * CHUNK
        aud = np.concatenate([aud, np.zeros(n - len(aud), np.float32)])
        lp = np.concatenate([s.step(aud[o:o + CHUNK])[0] for o in range(0, n, CHUNK)]).astype('<f4')
        i = next(ids)
        lp.tofile(os.path.join(OUT, f'{i:03d}.bin'))
        surah_words = [i for i, w in enumerate(words) if int(w['verse_key'].split(':')[0]) == surah]
        cases.append({'id': i, 'kind': 'intro', 'range': [surah_words[0], surah_words[-1]], 'frames': int(lp.shape[0]),
                      'labels': {}, 'seq': seq, 'ends': [], 'clip': reciter + '/intro-%d' % surah})
        print(reciter, surah, intro, flush=True)
    json.dump(cases, open(os.path.join(OUT, 'cases.json'), 'w'))


if __name__ == '__main__':
    if len(sys.argv) > 1 and sys.argv[1] == 'intro':
        intro_cases()
    elif len(sys.argv) > 1 and sys.argv[1] == 'long':
        long_sessions()
    elif len(sys.argv) > 1 and sys.argv[1] == 'natural':
        natural_repeats()
    else:
        main()
