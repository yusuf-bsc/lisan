"""Offline replay of a feed recording (the debug `--es feed` files): model log-probs once on the PC, so FeedTest can
replay the session as the phone does and measure false marks, false sounds and error -> sound latency.

    tools/.venv/Scripts/python tools/make_feed_case.py <name> <feed.f32> <gt.json> [labels.json]
Output: .cache/feeds/<name>.bin (float32 [frames][1025], 560 ms steps), <name>.json {frames, db (per 80 ms),
        gt [[word, end_ms]...] (words read correctly, index from 78:1), labels [{kind, word, t}...] (errors)}
"""
import json, os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import stream_ref as R

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, '.cache', 'feeds')
CHUNK = 8960  # 560 ms: the smallest step on every phone (docs/ADR/0012)


def main():
    name, feed, gt = sys.argv[1:4]
    labels = json.load(open(sys.argv[4], encoding='utf-8')) if len(sys.argv) > 4 else []
    x = np.fromfile(feed, np.float32)
    n = (len(x) // CHUNK + 1) * CHUNK
    x = np.concatenate([x, np.zeros(n - len(x), np.float32)])
    s = R.Stream(R.session(4, 'fastconformer_quran_streaming_int8mm.onnx'))
    lp = np.concatenate([s.step(x[o:o + CHUNK])[0] for o in range(0, n, CHUNK)]).astype('<f4')
    os.makedirs(OUT, exist_ok=True)
    lp.tofile(os.path.join(OUT, name + '.bin'))
    pcs = x[:len(x) // 1280 * 1280].reshape(-1, 1280).astype(np.float64)
    db = np.round(20 * np.log10(np.sqrt((pcs ** 2).mean(1)) + 1e-9), 1).tolist()
    json.dump({'frames': int(lp.shape[0]), 'db': db, 'gt': json.load(open(gt)), 'labels': labels},
              open(os.path.join(OUT, name + '.json'), 'w', encoding='utf-8'), ensure_ascii=False)
    print(name, lp.shape[0], 'frames')


if __name__ == '__main__':
    main()
