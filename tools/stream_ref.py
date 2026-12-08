"""Reference streaming decode of the cache-aware FastConformer (Python, onnxruntime CPU).

Ground truth for the Kotlin port (frontend + cache plumbing) and a desktop timing check.
    tools/.venv/Scripts/python tools/stream_ref.py [chunk_ms=160] [n_clips=5]
    tools/.venv/Scripts/python tools/stream_ref.py fixture   # writes Kotlin test fixture
"""
import json, os, sys, time
import numpy as np, onnxruntime as ort

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
M = os.path.join(ROOT, '.cache', 'models', 'streaming')
CFG = json.load(open(os.path.join(M, 'streaming_config.json')))
FE = CFG['frontend']
VOCAB = json.load(open(os.path.join(M, 'quran_ctc_tokens.json'), encoding='utf-8'))['tokens']
BLANK = CFG['blank_id']
BASIS = np.fromfile(os.path.join(M, 'mel_basis_80x257.bin'), dtype='<f4').reshape(80, 257)
WIN = np.zeros(512, np.float32)
WIN[56:456] = np.hanning(400)  # symmetric Hann, centered in the 512 FFT frame (torch.stft center=True)
SKIP_SILENCE = os.environ.get('LISAN_SKIP_SILENCE', '1') == '1'  # 0: the old frontend, for A/B


class Stream:
    def __init__(self, sess):
        self.sess = sess
        self.prev = 0.0          # last raw sample for pre-emphasis
        self.started = False
        self.buf = np.zeros(256, np.float32)  # center=True: 256 zero samples before t=0
        self.n = np.full(80, FE['welford_prior_count'], np.float64)
        self.mean = np.array(FE['welford_prior_mean'], np.float64)
        self.m2 = np.array(FE['welford_prior_var'], np.float64) * (self.n - 1)
        self.melcache = np.zeros((80, CFG['cache_shapes']['pre_encode_mel_cache_frames']), np.float32)
        cs = CFG['cache_shapes']
        self.cch = np.zeros(cs['cache_last_channel'], np.float32)
        self.ctm = np.zeros(cs['cache_last_time'], np.float32)
        self.clen = np.zeros(1, np.int64)

    def mel(self, x):
        pe = np.empty_like(x)
        pe[0] = x[0] if not self.started else x[0] - FE['preemph'] * self.prev
        pe[1:] = x[1:] - FE['preemph'] * x[:-1]
        self.prev, self.started = float(x[-1]), True
        b = np.concatenate([self.buf, pe])
        nf = 0 if len(b) < 512 else 1 + (len(b) - 512) // 160
        frames = np.stack([b[t * 160:t * 160 + 512] * WIN for t in range(nf)]) if nf else np.zeros((0, 512))
        self.buf = b[nf * 160:]
        p = np.abs(np.fft.rfft(frames, axis=1)) ** 2
        e = p @ BASIS.T
        lm = np.log(e + FE['log_zero_guard']).astype(np.float32)  # [T, 80]
        for t in range(nf):  # causal Welford, normalize with stats that include the current frame
            if SKIP_SILENCE and (e[t] < FE['log_zero_guard']).all():
                pass  # digital silence stays out of the statistics (Frontend.kt, docs/ADR/0021)
            else:
                self.n += 1
                d = lm[t] - self.mean
                self.mean += d / self.n
                self.m2 += d * (lm[t] - self.mean)
            lm[t] = (lm[t] - self.mean) / (np.sqrt(np.maximum(self.m2 / (self.n - 1), 1e-10)) + 1e-5)
        return lm.T  # [80, T]

    def step(self, pcm):
        new = self.mel(pcm)
        x = np.concatenate([self.melcache, new], axis=1)[None]
        self.melcache = x[0, :, -self.melcache.shape[1]:]
        lp, _, self.cch, self.ctm, self.clen = self.sess.run(None, {
            'audio_signal': x, 'length': np.array([x.shape[2]], np.int64),
            'cache_last_channel': self.cch, 'cache_last_time': self.ctm, 'cache_last_channel_len': self.clen})
        return lp[0], new.shape[1]


def greedy(lp):
    out, last = [], -1
    for i in lp.argmax(1):
        if i != BLANK and i != last:
            out.append(int(i))
        last = i
    return out


def lev(a, b):
    d = list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        p, d[0] = d[0], i
        for j, y in enumerate(b, 1):
            p, d[j] = d[j], min(d[j] + 1, d[j - 1] + 1, p + (x != y))
    return d[-1]


def text(ids):
    return ''.join(VOCAB[i] for i in ids).replace('▁', ' ').strip()


def session(threads=4, name='fastconformer_quran_streaming_int8.onnx'):
    o = ort.SessionOptions()
    o.intra_op_num_threads = threads
    return ort.InferenceSession(os.path.join(M, name), o,
                                providers=['CPUExecutionProvider'])


def run(sess, audio, chunk_ms):
    s, n = Stream(sess), 16 * chunk_ms
    lps, times = [], []
    for i in range(0, len(audio) - n + 1, n):
        t0 = time.perf_counter()
        lp, _ = s.step(audio[i:i + n])
        times.append((time.perf_counter() - t0) * 1000)
        lps.append(lp)
    return np.concatenate(lps), times


def main():
    if sys.argv[1:2] == ['fixture']:
        return fixture()
    chunk = int(sys.argv[1]) if len(sys.argv) > 1 else 160
    nclip = int(sys.argv[2]) if len(sys.argv) > 2 else 5
    sess = session()
    man = json.load(open(os.path.join(ROOT, 'public', 'bench-audio', 'manifest.json'), encoding='utf-8'))
    q = {(v['surah'], v['ayah']): v for v in json.load(open(os.path.join(M, 'quran.json'), encoding='utf-8'))['verses']}
    clips = man['clips'] if isinstance(man, dict) and 'clips' in man else man
    tot_e = tot_n = 0
    alltimes = []
    for c in clips[:nclip]:
        audio = np.fromfile(os.path.join(ROOT, 'public', 'bench-audio', c['id'] + '.f32'), np.float32)
        audio = np.concatenate([audio, np.zeros(16 * 1200, np.float32)])  # flush the tail
        lp, times = run(sess, audio, chunk)
        alltimes += times[3:]
        hyp = greedy(lp)
        ref = q[(c['surah'], c['ayah'])]['token_ids']
        e = lev(hyp, ref)
        tot_e, tot_n = tot_e + e, tot_n + len(ref)
        print(f"{c['surah']}:{c['ayah']} TER {e}/{len(ref)}  {text(hyp)}")
    print(f'chunk {chunk} ms: token error {100 * tot_e / tot_n:.1f}%, step p50 {np.percentile(alltimes, 50):.1f} '
          f'p95 {np.percentile(alltimes, 95):.1f} ms')


def fixture():
    """Small fixture for the Kotlin frontend test: 1 s of a real clip, its normalized mel, and greedy ids."""
    sess = session()
    man = json.load(open(os.path.join(ROOT, 'public', 'bench-audio', 'manifest.json'), encoding='utf-8'))
    clips = man['clips'] if isinstance(man, dict) and 'clips' in man else man
    audio = np.fromfile(os.path.join(ROOT, 'public', 'bench-audio', clips[0]['id'] + '.f32'), np.float32)[:16000 * 3]
    s = Stream(sess)
    mels, ids = [], []
    lps = []
    for i in range(0, len(audio), 2560):
        lp, _ = s.step(audio[i:i + 2560])
        lps.append(lp)
    s2 = Stream(sess)
    for i in range(0, 16000, 2560):
        mels.append(s2.mel(audio[i:i + 2560]))
    out = {'pcm': audio.tolist(), 'mel_first_1s': np.concatenate(mels, 1).T.tolist(),
           'greedy_160ms': greedy(np.concatenate(lps))}
    dst = os.path.join(ROOT, 'shared', 'src', 'androidUnitTest', 'resources', 'stream_fixture.json')
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    json.dump(out, open(dst, 'w'))
    print('fixture ->', dst, len(out['greedy_160ms']), 'tokens')


if __name__ == '__main__':
    main()
