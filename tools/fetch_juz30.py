"""Juz 30 data for the APK: word layout, QCF V2 page fonts, trimmed word-by-word audio.

Source: public Quran.com API v4 + qurancdn (Quran Foundation). QF Content API credentials in .env are
empty, see docs/ADR/0004-sumber-data-juz30.md. Model tokens come from the model's own quran.json.

    tools/.venv/Scripts/python tools/fetch_juz30.py
Output: shared/src/commonMain/composeResources/{files/juz30.json, font/p582.ttf.., font/inter.ttf, font/kfgqpc_hafs.ttf}
        androidApp/src/main/assets/quran/wbw/078_001_001.ogg..
"""
import io, json, os, sys, time, urllib.request
import av, numpy as np

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, 'androidApp', 'src', 'main', 'assets', 'quran')
RES = os.path.join(ROOT, 'shared', 'src', 'commonMain', 'composeResources')
UI_FONTS = {  # UI font (OFL) and the KFGQPC Hafs font for hint letters, chips and page numbers
    'inter.ttf': 'https://cdn.jsdelivr.net/gh/google/fonts@main/ofl/inter/Inter%5Bopsz,wght%5D.ttf',
    'kfgqpc_hafs.ttf': 'https://static.qurancdn.com/fonts/quran/hafs/uthmanic_hafs/UthmanicHafs1Ver18.ttf',
}
CACHE = os.path.join(ROOT, '.cache', 'juz30')
MODEL = os.path.join(ROOT, '.cache', 'models', 'streaming')
PAGES = range(582, 605)
API = 'https://api.quran.com/api/v4'
FIELDS = 'code_v2,text_uthmani,text_imlaei,page_number,line_number,char_type_name,verse_key,position'


def get(url, path=None):
    if path and os.path.exists(path):
        return open(path, 'rb').read()
    for attempt in range(5):
        try:
            req = urllib.request.Request(url, headers={'User-Agent': 'lisan-data-fetch'})
            data = urllib.request.urlopen(req, timeout=60).read()
            break
        except Exception as e:  # flaky network: retry with backoff, then give up loudly
            if attempt == 4:
                raise RuntimeError(f'{url}: {e}')
            time.sleep(2 ** attempt)
    if path:
        os.makedirs(os.path.dirname(path), exist_ok=True)
        open(path, 'wb').write(data)
    return data


def trim_normalize(mp3: bytes, sr=48000):
    """Decode, cut leading/trailing silence (-30 dB under peak, 10 ms pad), peak-normalize to -1 dBFS."""
    c = av.open(io.BytesIO(mp3))
    rs = av.AudioResampler(format='flt', layout='mono', rate=sr)
    pcm = np.concatenate([f.to_ndarray().reshape(-1) for fr in c.decode(audio=0) for f in rs.resample(fr)]
                         + [f.to_ndarray().reshape(-1) for f in rs.resample(None)])
    win = sr // 100  # 10 ms RMS frames
    n = len(pcm) // win
    rms = np.sqrt((pcm[:n * win].reshape(n, win) ** 2).mean(1) + 1e-12)
    loud = np.nonzero(rms > rms.max() * 10 ** (-30 / 20))[0]
    a, b = max(loud[0] - 1, 0) * win, min(loud[-1] + 2, n) * win
    lead_ms = a * 1000 // sr
    out = pcm[a:b] * (10 ** (-1 / 20) / max(np.abs(pcm[a:b]).max(), 1e-6))
    return out.astype(np.float32), lead_ms


def encode_opus(pcm, sr=48000):
    buf = io.BytesIO()
    c = av.open(buf, 'w', format='ogg')
    s = c.add_stream('libopus', rate=sr)
    s.bit_rate = 32000
    s.layout = 'mono'
    frame = av.AudioFrame.from_ndarray(pcm.reshape(1, -1), format='flt', layout='mono')
    frame.sample_rate = sr
    for p in s.encode(frame):
        c.mux(p)
    for p in s.encode(None):
        c.mux(p)
    c.close()
    return buf.getvalue()


def word_records(v, vocab, mq):
    """Mushaf word records of one API verse, with the model's tokens split at '▁' (must match the mushaf word count)."""
    s, a = map(int, v['verse_key'].split(':'))
    ws = [w for w in v['words'] if w['char_type_name'] == 'word']
    groups = []
    for t in mq[(s, a)]['token_ids']:
        if vocab[t].startswith('▁') or not groups:
            groups.append([])
        groups[-1].append(t)
    norm = mq[(s, a)]['normalized'].split(' ')
    if len(groups) == len(ws) + 4 and 'سْمِ' in norm[0]:  # model text glues basmalah onto e.g. 95:1
        groups, norm = groups[4:], norm[4:]
    parts = [len(w['text_imlaei'].split(' ')) for w in ws]  # one mushaf word may be two (37:130 إِلْ يَاسِينَ)
    if len(groups) != len(ws) and len(groups) == sum(parts):
        gs, ns, i = [], [], 0
        for k in parts:
            gs.append([t for g in groups[i:i + k] for t in g]); ns.append(' '.join(norm[i:i + k])); i += k
        groups, norm = gs, ns
    if len(groups) != len(ws):
        sys.exit(f'{v["verse_key"]}: {len(groups)} token words vs {len(ws)} mushaf words')
    out, gi = [], 0
    for w in v['words']:
        rec = {k: w[k] for k in ('id', 'verse_key', 'position', 'page_number', 'line_number',
                                 'char_type_name', 'code_v2', 'text_uthmani')}
        rec['hizb'] = v['hizb_number']
        if w['char_type_name'] == 'word':
            rec['imlaei'] = w['text_imlaei']  # spelling the recognizer is compared with (ADR 0010); Uthmani is shown
            rec['tokens'] = groups[gi]
            rec['norm'] = norm[gi]
            gi += 1
        out.append(rec)
    return out


def verse_record(v, page):
    s, a = map(int, v['verse_key'].split(':'))
    return {'key': v['verse_key'], 'surah': s, 'ayah': a, 'page': page, 'hizb': v['hizb_number']}


def header_lines(words):
    """Lines without words before each x:1: surah name, then basmalah (none for 9; for 1 the basmalah is ayah 1).
    They may wrap to the previous page (header on line 15, basmalah on next page's line 1)."""
    lines = []
    for w in words:
        if w['char_type_name'] == 'word' and w['verse_key'].endswith(':1') and w['position'] == 1:
            s = int(w['verse_key'].split(':')[0])
            for back, kind in ((2, 'surah_name'), (1, 'basmallah')) if s not in (1, 9) else ((1, 'surah_name'),):
                p, L = w['page_number'], w['line_number'] - back
                if L < 1:
                    p, L = p - 1, L + 15
                lines.append({'page': p, 'line': L, 'type': kind, 'surah': s})
    return lines


def wbw_audio(words, out_dir):
    """Trimmed, normalized Opus clip per word (the reciter's word for corrections and hints); sets audio_ms."""
    os.makedirs(out_dir, exist_ok=True)
    lead = []
    todo = [w for w in words if w['char_type_name'] == 'word']
    names = ['%03d_%03d_%03d' % (*map(int, w['verse_key'].split(':')), w['position']) for w in todo]
    from concurrent.futures import ThreadPoolExecutor  # network-bound: fetch into the cache 8 at a time first
    with ThreadPoolExecutor(8) as ex:
        list(ex.map(lambda n: get(f'https://audio.qurancdn.com/wbw/{n}.mp3', os.path.join(CACHE, 'wbw', n + '.mp3')), names))
    for i, w in enumerate(todo):
        s, a = map(int, w['verse_key'].split(':'))
        name = f'{s:03d}_{a:03d}_{w["position"]:03d}'
        mp3 = get(f'https://audio.qurancdn.com/wbw/{name}.mp3', os.path.join(CACHE, 'wbw', name + '.mp3'))
        pcm, lead_ms = trim_normalize(mp3)
        open(os.path.join(out_dir, name + '.ogg'), 'wb').write(encode_opus(pcm))
        lead.append(lead_ms)
        w['audio_ms'] = len(pcm) * 1000 // 48000
        if i % 500 == 0:
            print(f'audio {i}/{len(todo)}', flush=True)
    return todo, lead


def main():
    vocab = json.load(open(os.path.join(MODEL, 'quran_ctc_tokens.json'), encoding='utf-8'))['tokens']
    mq = {(v['surah'], v['ayah']): v for v in
          json.load(open(os.path.join(MODEL, 'quran.json'), encoding='utf-8'))['verses']}
    chapters = {c['id']: c for c in json.loads(get(f'{API}/chapters?language=id',
                                                   os.path.join(CACHE, 'chapters.json')))['chapters']}

    words, verses = [], []
    for p in PAGES:
        d = json.loads(get(f'{API}/verses/by_page/{p}?words=true&word_fields={FIELDS}&per_page=50&fields=text_uthmani',
                           os.path.join(CACHE, 'pages-imlaei', f'{p}.json')))
        assert d['pagination']['total_pages'] == 1, p
        for v in d['verses']:
            verses.append(verse_record(v, p))
            words += word_records(v, vocab, mq)
    lines = header_lines(words)
    for p in PAGES:
        used = {w['line_number'] for w in words if w['page_number'] == p} | \
               {h['line'] for h in lines if h['page'] == p}
        missing = set(range(1, 16)) - used
        assert not missing, f'page {p}: unexplained empty lines {missing}'

    surahs = sorted({v['surah'] for v in verses})
    out = {
        'source': 'api.quran.com v4 (Quran Foundation); tokens: yousifgamalo/quran-asr-onnx quran.json',
        'pages': list(PAGES),
        'surahs': [{'id': s, 'name_arabic': chapters[s]['name_arabic'], 'name': chapters[s]['name_simple'],
                    'name_id': chapters[s]['translated_name']['name'], 'verses': chapters[s]['verses_count'],
                    'bismillah_pre': chapters[s]['bismillah_pre']} for s in surahs],
        'header_lines': lines,
        'words': words,
    }

    os.makedirs(os.path.join(RES, 'font'), exist_ok=True)
    os.makedirs(os.path.join(RES, 'files'), exist_ok=True)
    os.makedirs(os.path.join(OUT, 'wbw'), exist_ok=True)
    for name, url in UI_FONTS.items():
        open(os.path.join(RES, 'font', name), 'wb').write(get(url, os.path.join(CACHE, 'fonts', name)))
    # compose resources' Font() has no variation settings: static Inter instances per weight
    from fontTools.ttLib import TTFont
    from fontTools.varLib import instancer
    for w in (400, 500, 600, 700, 800):
        f = instancer.instantiateVariableFont(TTFont(os.path.join(RES, 'font', 'inter.ttf')), {'wght': w, 'opsz': 14})
        f.save(os.path.join(RES, 'font', f'inter_{w}.ttf'))
    os.remove(os.path.join(RES, 'font', 'inter.ttf'))
    for p in PAGES:
        open(os.path.join(RES, 'font', f'p{p}.ttf'), 'wb').write(
            get(f'https://static.qurancdn.com/fonts/quran/hafs/v2/ttf/p{p}.ttf',
                os.path.join(CACHE, 'fonts', f'p{p}.ttf')))

    todo, lead = wbw_audio(words, os.path.join(OUT, 'wbw'))
    if lead:
        print(f'trimmed lead silence ms: median {int(np.median(lead))}, max {max(lead)}')

    json.dump(out, open(os.path.join(RES, 'files', 'juz30.json'), 'w', encoding='utf-8'), ensure_ascii=False,
              separators=(',', ':'))
    print(f'{len(verses)} verses, {len(todo)} words, {len(lines)} header lines -> {RES}, {OUT}')


if __name__ == '__main__':
    main()
