"""Model log-probs of a recording, stepped like the phone, for ReplayTest (a session replayed offline with its events).

    tools/.venv/Scripts/python tools/make_replay.py <name> <session.f32>          # debug build audio (files/sessions)
    tools/.venv/Scripts/python tools/make_replay.py <name> <a.mp3> <b.mp3> ...   # ayah files, 1 s apart
Output: .cache/replay/<name>.bin (float32 [frames][1025]) and <name>.json {frames, db (per 80 ms)}.
Steps: 1120 ms until ~2 s of speech (Pacer.opening), then 560 ms; the mic's first 1.2 s of digital zeros are added
in front of mp3 input. The blind watchdog (Murojaah, docs/ADR/0022) runs as on the phone (LISAN_WATCHDOG=0: off);
"t" holds each frame's audio time, so a stretch heard again comes twice.
"""
import json, os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import stream_ref as R
from make_harness import load16k

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, '.cache', 'replay')


def main():
    name, inputs = sys.argv[1], sys.argv[2:]
    if inputs[0].endswith('.f32'):
        x = np.fromfile(inputs[0], '<f4')
    else:
        gap = np.zeros(16000, np.float32)
        x = np.concatenate([np.zeros(19200, np.float32)] + [p for f in inputs for p in (load16k(f), gap)])
    x = x[:len(x) // 1280 * 1280]
    pcs = x.reshape(-1, 1280).astype(np.float64)
    db = np.round(20 * np.log10(np.sqrt((pcs ** 2).mean(1)) + 1e-9), 1)
    s = R.Stream(R.session(4, 'fastconformer_quran_streaming_int8mm.onnx'))
    out, times, o, voiced = [], [], 0, 0
    watchdog = os.environ.get('LISAN_WATCHDOG', '1') == '1'
    recent, hidden, since, rehears = [], 0, 0, []  # Murojaah's blind watchdog, same constants
    while o + 8960 <= len(x):
        ch = 17920 if voiced < 2000 and o + 17920 <= len(x) else 8960
        voiced += 80 * int((db[o // 1280:(o + ch) // 1280] > -55).sum())  # rough stand-in for NoiseFloor
        lp = s.step(x[o:o + ch])[0]
        for f, r in enumerate(lp):
            t = (o // 1280 + f + 1) * 80
            out.append(r); times.append(t); recent.append((o // 1280 + f, t)); recent = recent[-63:]
            if r.argmax() != 1024: hidden, since = 0, t
            elif r[:1024].max() >= -5: hidden += 1
        o += ch
        if watchdog and hidden >= int(os.environ.get('LISAN_HIDDEN_FRAMES', '6')):
            fv = next((t for p, t in recent if t > since and db[p] > -55), None)  # first voiced piece after the letter
            if fv is None: continue
            after = sum(1 for _, t in recent if t > max(since - 160, fv - 240))
            n = min(len(recent), -(-after // 7) * 7); n -= n % 7
            ps = recent[-n:]; warm = n - min(after, n)
            s.cch[:] = 0; s.ctm[:] = 0; s.clen[:] = 0
            for c in range(0, n, 7):
                chunk = ps[c:c + 7]
                lp2 = s.step(x[chunk[0][0] * 1280:(chunk[-1][0] + 1) * 1280])[0]
                for f, r in enumerate(lp2):
                    if c + f >= warm: out.append(r); times.append(chunk[f][1])
            hidden, since = 0, ps[-1][1]; rehears.append(round(o / 16000, 1))
    lp = np.stack(out).astype('<f4')
    os.makedirs(OUT, exist_ok=True)
    lp.tofile(os.path.join(OUT, name + '.bin'))
    json.dump({'frames': int(lp.shape[0]), 'db': db.tolist(), 't': times}, open(os.path.join(OUT, name + '.json'), 'w'))
    print(name, lp.shape[0], 'frames, heard again at', rehears)


if __name__ == '__main__':
    main()
