"""Juz packages for download (docs/ADR/0016): the same data the APK bundles for juz 30, one zip per juz.

    tools/.venv/Scripts/python tools/make_juz_pack.py 1 2 ... 10
    tools/.venv/Scripts/python tools/make_juz_pack.py --mut [a b] (after tools/make_mutasyabihat.py: adds the pairs of
        each built juz, or only juz a..b, to its juzNN.json as "mutasyabihat": [[a, b], ...], rebuilds tajwid.json,
        re-zips; a released pack must keep its bytes, so give the range of the new juz only)
Output: .cache/packs/juzNN.zip = {juzNN.json (mushaf words, imla'i + Uthmani, model tokens, header lines, surahs),
        font/pNNN.ttf (QCF V2 page fonts), wbw/SSS_AAA_WWW.ogg (trimmed word audio), tajwid.json (tools/make_tajwid.py)}
        .cache/packs/manifest.json = {"packs": [{"juz", "file", "size", "sha256", "pages", "words"}]}
Upload the zips and manifest.json to a GitHub Release (the app downloads only from there and checks size + SHA-256).
Sources: api.quran.com v4 + qurancdn (Quran Foundation); tokens from the model's quran.json.
"""
import hashlib, json, os, sys, zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import fetch_juz30 as F
import make_tajwid as T

PACKS = os.path.join(F.ROOT, '.cache', 'packs')


def juz_verses(n):
    """API verses of juz n (with words), in reading order."""
    out, page = [], 1
    while True:
        d = json.loads(F.get(f'{F.API}/verses/by_juz/{n}?words=true&word_fields={F.FIELDS}&per_page=50&page={page}',
                             os.path.join(F.ROOT, '.cache', 'juz', f'{n:02d}-{page}.json')))
        out += d['verses']
        if page >= d['pagination']['total_pages']:
            return out
        page += 1


def build(n, vocab, mq, chapters):
    d = os.path.join(PACKS, f'juz{n:02d}')
    words, verses = [], []
    for v in juz_verses(n):
        verses.append(F.verse_record(v, v['page_number']))
        words += F.word_records(v, vocab, mq)
    lines = F.header_lines(words)
    pages = sorted({w['page_number'] for w in words})
    for p in pages:  # a page shared with the next/previous juz has the other juz's lines in that pack
        used = {w['line_number'] for w in words if w['page_number'] == p} | {h['line'] for h in lines if h['page'] == p}
        missing = set(range(1, 16)) - used
        if missing and p not in (1, 2) and p not in (pages[0], pages[-1]):
            sys.exit(f'juz {n} page {p}: unexplained empty lines {missing}')
    surahs = sorted({v['surah'] for v in verses})
    os.makedirs(os.path.join(d, 'font'), exist_ok=True)
    for p in pages:
        open(os.path.join(d, 'font', f'p{p}.ttf'), 'wb').write(
            F.get(f'https://static.qurancdn.com/fonts/quran/hafs/v2/ttf/p{p}.ttf', os.path.join(F.CACHE, 'fonts', f'p{p}.ttf')))
    todo, _ = F.wbw_audio(words, os.path.join(d, 'wbw'))
    data = {
        'source': 'api.quran.com v4 (Quran Foundation); tokens: yousifgamalo/quran-asr-onnx quran.json',
        'juz': n, 'pages': pages,
        'surahs': [{'id': s, 'name_arabic': chapters[s]['name_arabic'], 'name': chapters[s]['name_simple'],
                    'name_id': chapters[s]['translated_name']['name'], 'verses': chapters[s]['verses_count'],
                    'bismillah_pre': chapters[s]['bismillah_pre']} for s in surahs],
        'header_lines': lines, 'words': words,
    }
    json.dump(data, open(os.path.join(d, f'juz{n:02d}.json'), 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
    taj = {'phonemes': ['∅'] + json.load(open(T.CFG, encoding='utf-8'))['phonemes'],
           'ayat': {v['key']: T.ayah(v['surah'], v['ayah']) for v in verses}}
    json.dump(taj, open(os.path.join(d, 'tajwid.json'), 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
    return zip_pack(n, len(todo))


def zip_pack(n, words):
    d = os.path.join(PACKS, f'juz{n:02d}')
    pages = json.load(open(os.path.join(d, f'juz{n:02d}.json'), encoding='utf-8'))['pages']
    z = os.path.join(PACKS, f'juz{n:02d}.zip')
    with zipfile.ZipFile(z, 'w') as zf:  # ogg/ttf are compressed already: only the json is deflated
        for root, _, files in os.walk(d):
            for f in sorted(files):
                path = os.path.join(root, f)
                zf.write(path, os.path.relpath(path, d), zipfile.ZIP_DEFLATED if f.endswith('.json') else zipfile.ZIP_STORED)
    sha = hashlib.sha256(open(z, 'rb').read()).hexdigest()
    return {'juz': n, 'file': os.path.basename(z), 'size': os.path.getsize(z), 'sha256': sha, 'pages': [pages[0], pages[-1]], 'words': words}


def add_mutasyabihat(packs, only=None):
    """Pairs (tools/make_mutasyabihat.py) touching each built juz go into its juzNN.json; the zip is rebuilt."""
    pairs = [p for f in sorted(os.listdir(PACKS)) if f.startswith('mutasyabihat_')
             for p in json.load(open(os.path.join(PACKS, f), encoding='utf-8'))]
    for n, info in packs.items():
        if only and n not in only:
            continue
        path = os.path.join(PACKS, f'juz{n:02d}', f'juz{n:02d}.json')
        data = json.load(open(path, encoding='utf-8'))
        keys = {w['verse_key'] for w in data['words']}
        data['mutasyabihat'] = [[p['a'], p['b']] for p in pairs if p['a'] in keys or p['b'] in keys]
        json.dump(data, open(path, 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
        verses = sorted({w['verse_key'] for w in data['words']}, key=lambda k: tuple(map(int, k.split(':'))))
        taj = {'phonemes': ['∅'] + json.load(open(T.CFG, encoding='utf-8'))['phonemes'],
               'ayat': {k: T.ayah(*map(int, k.split(':'))) for k in verses}}
        json.dump(taj, open(os.path.join(PACKS, f'juz{n:02d}', 'tajwid.json'), 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
        packs[n] = zip_pack(n, info['words'])
        print(f'juz {n}: {len(data["mutasyabihat"])} pasangan mutasyabihat', flush=True)


def main():
    vocab = json.load(open(os.path.join(F.MODEL, 'quran_ctc_tokens.json'), encoding='utf-8'))['tokens']
    mq = {(v['surah'], v['ayah']): v for v in json.load(open(os.path.join(F.MODEL, 'quran.json'), encoding='utf-8'))['verses']}
    chapters = {c['id']: c for c in json.loads(F.get(f'{F.API}/chapters?language=id', os.path.join(F.CACHE, 'chapters.json')))['chapters']}
    os.makedirs(PACKS, exist_ok=True)
    mf = os.path.join(PACKS, 'manifest.json')
    packs = {p['juz']: p for p in (json.load(open(mf))['packs'] if os.path.exists(mf) else [])}
    if sys.argv[1] == '--mut':
        add_mutasyabihat(packs, set(range(int(sys.argv[2]), int(sys.argv[3]) + 1)) if len(sys.argv) > 3 else None)
        json.dump({'packs': [packs[k] for k in sorted(packs)]}, open(mf, 'w'), indent=1)
        return
    for n in map(int, sys.argv[1:]):
        packs[n] = build(n, vocab, mq, chapters)
        p = packs[n]
        print(f'juz {n}: {p["size"] / 1e6:.1f} MB, {p["words"]} kata, hal. {p["pages"][0]}-{p["pages"][1]}', flush=True)
        json.dump({'packs': [packs[k] for k in sorted(packs)]}, open(mf, 'w'), indent=1)


if __name__ == '__main__':
    main()
