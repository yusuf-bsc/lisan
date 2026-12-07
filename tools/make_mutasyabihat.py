"""Mutasyabihat list for a range of juz (automatic, to be reviewed by a teacher): pairs of ayat that are easy to mix up
when reading from memory.
- "awal": the first 4 words are the same, in a group of 2-6 ayat (the reader may continue with the other ayah; a
  formula that opens more ayat, like "ya ayyuha alladhina amanu", is not listed);
- "mirip": the whole ayah is similar, letter edit similarity >= 0.6 without harakat (the app's similarAyah).

    tools/.venv/Scripts/python tools/make_mutasyabihat.py 1 10
Output: .cache/packs/mutasyabihat_<a>-<b>.json = [{"a": "2:35", "b": "7:19", "kind": "awal"|"mirip", "sim": 0.81}, ...]
"""
import json, os, re, sys
from difflib import SequenceMatcher

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import make_juz_pack as P

HARAKAT = re.compile('[ً-ٰٟۖ-ۭ]')


def lev_sim(x, y):
    prev = list(range(len(y) + 1))
    for i in range(1, len(x) + 1):
        cur = [i] + [0] * len(y)
        for j in range(1, len(y) + 1):
            cur[j] = min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (x[i - 1] != y[j - 1]))
        prev = cur
    return 1 - prev[-1] / max(len(x), len(y))


def main():
    a, b = int(sys.argv[1]), int(sys.argv[2])
    ayat = []
    for n in range(a, b + 1):
        for v in P.juz_verses(n):
            words = [HARAKAT.sub('', w['text_imlaei']) for w in v['words'] if w['char_type_name'] == 'word']
            ayat.append((v['verse_key'], words))
    tri = {}
    for i, (_, ws) in enumerate(ayat):
        for k in range(len(ws) - 2):
            tri.setdefault(tuple(ws[k:k + 3]), set()).add(i)
    opening = {}
    for _, ws in ayat:
        if len(ws) >= 4:
            opening[tuple(ws[:4])] = opening.get(tuple(ws[:4]), 0) + 1
    out = []
    for i, (ka, wa) in enumerate(ayat):
        cands = set().union(*(tri.get(tuple(wa[k:k + 3]), set()) for k in range(len(wa) - 2))) if len(wa) >= 3 else set()
        for j in sorted(c for c in cands if c > i):
            kb, wb = ayat[j]
            x, y = ' '.join(wa), ' '.join(wb)
            if len(wa) >= 4 and wa[:4] == wb[:4]:
                if 2 <= opening[tuple(wa[:4])] <= 6:
                    out.append({'a': ka, 'b': kb, 'kind': 'awal', 'sim': round(SequenceMatcher(None, x, y).ratio(), 2)})
            elif SequenceMatcher(None, x, y).quick_ratio() >= 0.6 and lev_sim(x, y) >= 0.6:
                out.append({'a': ka, 'b': kb, 'kind': 'mirip', 'sim': round(lev_sim(x, y), 2)})
    path = os.path.join(P.PACKS, f'mutasyabihat_{a}-{b}.json')
    json.dump(out, open(path, 'w', encoding='utf-8'), ensure_ascii=False, indent=0)
    print(len(ayat), 'ayat,', len(out), 'pasangan:', sum(o['kind'] == 'awal' for o in out), 'awal,', sum(o['kind'] == 'mirip' for o in out), 'mirip ->', path)


if __name__ == '__main__':
    main()
