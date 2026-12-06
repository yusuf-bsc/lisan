"""Adds the model's own spelling of every Juz 30 word to juz30.json ("tokens2", docs/ADR/0009).

The expected tokens come from the model's quran.json (full Uthmani diacritics). In streaming use the model writes the
same words differently (no sukun, ya for alif maqsura, other splits), so a word could only be matched by forcing
tokens through. This reads each ayah from the bundled word-by-word reciter audio (joined with short gaps, 560 ms
streaming like the app), greedy-decodes it, splits at word starts, and stores the result where it differs.

    tools/.venv/Scripts/python tools/observe_tokens.py     # after fetch_model.py and fetch_juz30.py
"""
import json, os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import stream_ref as R
from make_harness import DATA, WBW, load16k

CHUNK = 8960


def main():
    data = json.load(open(DATA, encoding='utf-8'))
    vocab = json.load(open(os.path.join(R.ROOT, '.cache', 'models', 'streaming', 'quran_ctc_tokens.json'), encoding='utf-8'))['tokens']
    words = [w for w in data['words'] if w['char_type_name'] == 'word']
    ayahs = {}
    for w in words:
        ayahs.setdefault(w['verse_key'], []).append(w)
    sess = R.session(4, 'fastconformer_quran_streaming_int8mm.onnx')
    added = skipped = 0
    for vk, ws in ayahs.items():
        s, a = map(int, vk.split(':'))
        parts = [np.zeros(16 * 300, np.float32)]
        for w in ws:
            parts += [load16k(os.path.join(WBW, '%03d_%03d_%03d.ogg' % (s, a, w['position']))), np.zeros(16 * 80, np.float32)]
        parts.append(np.zeros(16 * 1200, np.float32))
        x = np.concatenate(parts)
        n = (len(x) // CHUNK + 1) * CHUNK
        x = np.concatenate([x, np.zeros(n - len(x), np.float32)])
        st = R.Stream(sess)
        ids = R.greedy(np.concatenate([st.step(x[o:o + CHUNK])[0] for o in range(0, n, CHUNK)]))
        groups = []
        for t in ids:
            if vocab[t].startswith('▁') or not groups:
                groups.append([])
            groups[-1].append(int(t))
        if len(groups) != len(ws):
            skipped += 1
            continue
        for w, g in zip(ws, groups):
            w.pop('tokens2', None)
            if g != w['tokens']:
                w['tokens2'] = g; added += 1
    json.dump(data, open(DATA, 'w', encoding='utf-8'), ensure_ascii=False)
    print(f'{added} words with a second spelling; {skipped} of {len(ayahs)} ayahs skipped (word count differs)')


if __name__ == '__main__':
    main()
