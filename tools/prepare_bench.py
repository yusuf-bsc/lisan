"""Prepares M0 bench data. Run once:  tools/.venv/Scripts/python tools/prepare_bench.py

- Downloads EveryAyah Juz 30 clips (surah 78 + 99..114) for two reciters, decodes them to 16 kHz mono float32
  (public/bench-audio/<reciter>/<sss><aaa>.f32) so the browser and Python see identical samples.
- Writes the Python reference decode (Hisnlabs inference.py: 0.4 s lead padding, full context, int8, CPU EP)
  into public/bench-audio/manifest.json, to check the TS mel + onnxruntime-web path end to end.
- Downloads one word recording (QF wbw 078_001_001) for the correction-playback latency test.
- Writes the golden mel fixture for the unit test (synthetic signal, faster-whisper FeatureExtractor, padding=0).
Audio is for local measurement only and is gitignored (EveryAyah / Quran.com terms apply).
"""
import json, os, urllib.request
import numpy as np, onnxruntime as ort
from faster_whisper.audio import decode_audio
from faster_whisper.feature_extractor import FeatureExtractor

OUT = 'public/bench-audio'
RECITERS = {'qahtani': 'Khaalid_Abdullaah_al-Qahtaanee_192kbps', 'husary': 'Husary_64kbps'}
AYAT = {78: 40, 99: 8, 100: 11, 101: 11, 102: 8, 103: 3, 104: 9, 105: 5, 106: 4, 107: 7, 108: 3,
        109: 6, 110: 3, 111: 5, 112: 4, 113: 5, 114: 6}
LEAD = int(16000 * 0.4)
fe = FeatureExtractor(feature_size=80)
cfg = json.load(open('public/models/tajweed-v2/config.json', encoding='utf-8'))
sess = ort.InferenceSession('public/models/tajweed-v2/model-int8.onnx', providers=['CPUExecutionProvider'])


def get(url, path):
    if not os.path.exists(path):
        os.makedirs(os.path.dirname(path), exist_ok=True)
        req = urllib.request.Request(url, headers={'User-Agent': 'bench-fetch'})
        with urllib.request.urlopen(req) as r, open(path + '.part', 'wb') as f:
            f.write(r.read())
        os.replace(path + '.part', path)


def hear(audio):  # same as Hisnlabs inference.py hear(), phoneme string only
    audio = np.concatenate([np.zeros(LEAD, np.float32), audio, np.zeros(LEAD, np.float32)])
    mel = fe(audio, padding=0)
    mel = mel[:, : min(3000, mel.shape[1] // 2 * 2)]
    lp = sess.run(None, {'mel': mel[None].astype(np.float32), 'riwaya': np.array([0], np.int64)})[0][0]
    out, prev = [], 0
    for i in lp.argmax(-1):
        if i != prev and i != 0:
            out.append(cfg['phonemes'][i - 1])
        prev = i
    return ''.join(out)


clips = []
for key, folder in RECITERS.items():
    for s, n in AYAT.items():
        for a in range(1, n + 1):
            cid = f'{s:03d}{a:03d}'
            mp3 = f'.cache/everyayah/{folder}/{cid}.mp3'
            get(f'https://everyayah.com/data/{folder}/{cid}.mp3', mp3)
            x = decode_audio(mp3, sampling_rate=16000).astype(np.float32)
            os.makedirs(f'{OUT}/{key}', exist_ok=True)
            x.tofile(f'{OUT}/{key}/{cid}.f32')
            clips.append({'id': f'{key}/{cid}', 'reciter': key, 'surah': s, 'ayah': a,
                          'samples': int(x.size), 'refHeard': hear(x)})
    print(key, 'ok')

get('https://audio.qurancdn.com/wbw/078_001_001.mp3', f'{OUT}/wbw/078_001_001.mp3')
json.dump({'lead': LEAD, 'clips': clips}, open(f'{OUT}/manifest.json', 'w', encoding='utf-8'), ensure_ascii=False)

# Golden mel: deterministic chirp + noise, 0.5 s, odd length on purpose to exercise the reflect padding.
rng = np.random.default_rng(7)
t = np.arange(8123) / 16000
sig = (0.5 * np.sin(2 * np.pi * (200 + 3000 * t) * t) + 0.05 * rng.standard_normal(t.size)).astype(np.float32)
sig.tofile('src/ml/__fixtures__/mel-input.f32')
fe(sig, padding=0).astype(np.float32).tofile('src/ml/__fixtures__/mel-golden.f32')
print('clips', len(clips), 'mel frames', fe(sig, padding=0).shape)
