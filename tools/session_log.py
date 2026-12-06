"""Summarize a Lisan session log (debug builds write one per session, no audio).

    adb pull /sdcard/Android/data/app.lisan.debug/files/sessions .cache/sessions
    tools/.venv/Scripts/python tools/session_log.py .cache/sessions/<file>.jsonl [ground_truth.json]

Prints how far the reader is behind the mic over time (inference queue vs. aligner): per step "lag" is capture of the
newest processed audio -> its decision; "q" is audio still queued. With a ground truth [[word, end_ms], ...] (word index
relative to the range start, end time in the recording, for --es feed sessions) it also prints the screen lag: how long
the word after the marker has already been finished while the marker has not moved on (0 while on track or silent).
"""
import json, sys

def pct(xs, q):
    xs = sorted(xs)
    return xs[int((len(xs) - 1) * q)] if xs else -1

def main():
    rows = []
    for l in open(sys.argv[1], encoding='utf-8'):
        try: rows.append(json.loads(l))
        except ValueError: pass  # a line cut short when the app was killed
    head = rows[0]
    steps = [r for r in rows if 'step' in r and 'lag' in r]
    events = [r for r in rows if 'ev' in r]
    print('sesi:', head.get('start'), 'biaya warm-up', head.get('cost'), 'langkah awal', head.get('step'))
    print('langkah: %d, durasi %.0f s' % (len(steps), steps[-1]['t'] / 1000 if steps else 0))
    for name in ('lag', 'q', 'cost'):
        xs = [r[name] for r in steps]
        print('  %-4s p50 %5d  p95 %5d  max %5d ms' % (name, pct(xs, .5), pct(xs, .95), max(xs, default=-1)))
    # per 30 s window: step sizes used, worst lag and queue, slowdown, noise floor
    print('  jendela  langkah            lag-max  q-max  lambat  derau')
    for w0 in range(0, int(steps[-1]['t']) + 1 if steps else 0, 30000):
        ws = [r for r in steps if w0 <= r['t'] < w0 + 30000]
        if not ws: continue
        used = {}
        for r in ws: used[r['step']] = used.get(r['step'], 0) + 1
        print('  %4ds    %-18s %6d %6d   %4.2f  %5d' % (w0 / 1000, ' '.join('%d×%d' % (n, s) for s, n in sorted(used.items())),
              max(r['lag'] for r in ws), max(r['q'] for r in ws), ws[-1]['slow'], ws[-1]['floor']))
    kinds = {}
    for e in events:
        k = e['ev'].split('(')[0]; kinds[k] = kinds.get(k, 0) + 1
    print('event:', kinds)
    if len(sys.argv) > 2:
        gt = {w: end for w, end in json.load(open(sys.argv[2]))}
        lag = [max(0, r['t'] - gt[r['mark'] + 1]) for r in steps if r['mark'] + 1 in gt]
        print('lag layar (kata sesudah penanda sudah selesai dibaca sejak): p50 %d p95 %d max %d ms' % (pct(lag, .5), pct(lag, .95), max(lag, default=-1)))
        print('  langkah dengan penanda tertinggal > 1 s: %d dari %d' % (sum(x > 1000 for x in lag), len(lag)))

if __name__ == '__main__':
    main()
