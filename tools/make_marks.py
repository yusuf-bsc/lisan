"""Ruku' ends and sajdah ayat for the page view (the ع and ۩ beside the ayah number), from the Quran Foundation verse
data the packs are built from: ruku_number, and the ۩ the Uthmani text carries (sajdah_number lists 14, without
22:77, which the Madinah mushaf marks). Bundled in the APK, so packs already released get them too.

    tools/.venv/Scripts/python tools/make_marks.py      (after make_juz_pack.py 1 … 29; juz 30 from fetch_juz30.py)
Output: shared/src/commonMain/composeResources/files/marks.json = {"ruku": ["2:7", ...], "sajdah": ["7:206", ...]}
"""
import glob, json, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import fetch_juz30 as F
import make_juz_pack as P


def main():
    verses = [v for n in range(1, 30) for v in P.juz_verses(n)]
    for f in sorted(glob.glob(os.path.join(F.CACHE, 'pages-imlaei', '*.json')), key=lambda f: int(os.path.basename(f)[:-5])):
        verses += json.load(open(f, encoding='utf-8'))['verses']
    assert len(verses) == 6236 and len({v['verse_key'] for v in verses}) == 6236, len(verses)
    ruku = [v['verse_key'] for v, nxt in zip(verses, verses[1:] + [None]) if nxt is None or nxt['ruku_number'] != v['ruku_number']]
    sajdah = [v['verse_key'] for v in verses if any('۩' in w.get('text_uthmani', '') for w in v['words'])]
    assert len(sajdah) == 15, sajdah
    out = os.path.join(F.ROOT, 'shared', 'src', 'commonMain', 'composeResources', 'files', 'marks.json')
    json.dump({'source': 'api.quran.com v4 (Quran Foundation): ruku_number; ۩ in text_uthmani', 'ruku': ruku, 'sajdah': sajdah},
              open(out, 'w', encoding='utf-8'), separators=(',', ':'))
    print(f'{len(ruku)} ruku\', sajdah: {" ".join(sajdah)}')


if __name__ == '__main__':
    main()
