"""Reference phonetic script and tajwid rule spans per ayah, for the per-ayah tajwid notes (docs/ADR/0015).

Phonetizer: quran-transcript (MIT, pip; PC only). The app compares tajweed-v2's output (Hisnlabs, Apache-2.0) with
these references; nothing of this runs during murojaah except the comparison.

    tools/.venv/Scripts/python tools/make_tajwid.py [first_surah last_surah]
Output: shared/src/commonMain/composeResources/files/tajwid30.json, androidApp/src/main/assets/tajwid/tajweed-v2-int8.onnx
    (the model from public/models/tajweed-v2, fetched by `npm run fetch:model`)
    {"phonemes": [...model vocab...], "ayat": {"78:1": {"ph": "...", "rules": [[start, end, kind, name_ar, word], ...]}}}
    start/end index "ph" (end exclusive); word = 1-based word position in the ayah.
"""
import json, os, shutil, sys
import quran_transcript as qt

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, 'shared', 'src', 'commonMain', 'composeResources', 'files', 'tajwid30.json')
CFG = os.path.join(ROOT, 'public', 'models', 'tajweed-v2', 'config.json')
# Hafs 'an 'Asim (Shatibiyyah) as the model was trained; madd lengths only matter for the obligatory madd (>= 4)
MOSHAF = qt.MoshafAttributes(rewaya='hafs', madd_monfasel_len=4, madd_mottasel_len=4, madd_mottasel_waqf=4, madd_aared_len=4)
# rule classes the notes cover (others: izhar, hamzat wasl, tashdeed of non-nasals ... are not checked)
KINDS = {
    'MottaselMaddRule': 'madd_long', 'LazimMaddRule': 'madd_long',
    # idgham bighunnah is not checked: the model writes its ghunnah inconsistently on correct recitation (8 of 9 false
    # notes on Husary 2:1-30, both on Qahtani An-Naba)
    'MoshadadNoonRule': 'ghunnah', 'MoshadadMeemRule': 'ghunnah',
    'IkhfaaNoonRule': 'ikhfa', 'IkhfaaMeemRule': 'ikhfa', 'IqlabNoonRule': 'ikhfa', 'QalqalahRule': 'qalqalah',
}


def ayah(sura, aya):
    u = qt.Aya(sura, aya).get().uthmani
    o = qt.quran_phonetizer(u, MOSHAF, remove_spaces=True)
    ph = o.phonemes
    # phoneme index -> 1-based word position, through the Uthmani character each phoneme came from
    word_of = [0] * len(ph)
    w = 1
    for i, ch in enumerate(u):
        if ch == ' ':
            w += 1
            continue
        mp = o.mappings.mappings[i] if hasattr(o.mappings, 'mappings') else list(o.mappings)[i]
        for p in range(mp.start, min(mp.end, len(ph))):
            word_of[p] = w
    for p in range(1, len(ph)):  # phonemes with no source character take the word before them
        if word_of[p] == 0:
            word_of[p] = word_of[p - 1]
    rules, seen = [], set()
    for i, rs in enumerate(o.mappings.get_ph_to_tajweed_rules(ph)[:len(ph)]):
        for rule, meta in rs or []:
            kind = KINDS.get(type(rule).__name__)
            s, e = meta.pivot
            if kind and (s, e, kind) not in seen and e <= len(ph):
                seen.add((s, e, kind))
                rules.append([s, e, kind, rule.name.ar, word_of[min(s, len(ph) - 1)]])
    # waqf at the ayah end: ta marbutah is read as haa (the phonetizer writes ه)
    if u.rstrip().endswith(('ةُ', 'ةَ', 'ةِ', 'ةٌ', 'ةً', 'ةٍ', 'ة')) and ph.endswith('ه'):
        rules.append([len(ph) - 1, len(ph), 'ta_marbutah', 'التاء المربوطة عند الوقف', word_of[-1]])
    return {'ph': ph, 'rules': sorted(rules)}


def main():
    first, last = (int(sys.argv[1]), int(sys.argv[2])) if len(sys.argv) > 2 else (78, 114)
    out = {'phonemes': ['∅'] + json.load(open(CFG, encoding='utf-8'))['phonemes'], 'ayat': {}}
    for s in range(first, last + 1):
        a = 1
        while True:
            try:
                out['ayat'][f'{s}:{a}'] = ayah(s, a)
            except Exception as e:  # past the last ayah of the surah; anything else is reported
                if 'out of range' not in str(e):
                    print(f'{s}:{a}: {type(e).__name__} {e}', file=sys.stderr)
                break
            a += 1
    json.dump(out, open(OUT, 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
    asset = os.path.join(ROOT, 'androidApp', 'src', 'main', 'assets', 'tajwid', 'tajweed-v2-int8.onnx')
    os.makedirs(os.path.dirname(asset), exist_ok=True)
    shutil.copyfile(os.path.join(os.path.dirname(CFG), 'model-int8.onnx'), asset)
    kinds = {}
    for v in out['ayat'].values():
        for r in v['rules']:
            kinds[r[2]] = kinds.get(r[2], 0) + 1
    print(len(out['ayat']), 'ayat,', os.path.getsize(OUT) // 1024, 'KB,', kinds)


if __name__ == '__main__':
    main()
