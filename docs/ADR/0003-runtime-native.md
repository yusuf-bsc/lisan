# ADR 0003 · Runtime native: frontend, mode chunk, input audio

- Status: diterima sebagian (2026-12-05). Angka A52 menyusul di `docs/M0-laporan.md` bagian "Native A52".

## Frontend model streaming

Kontrak input `fastconformer_quran_streaming_int8.onnx` (dari `streaming_config.json`, dicek dengan rujukan
Python `tools/stream_ref.py`):

- 16 kHz mono, pre-emphasis 0,97 kontinu antar-chunk.
- STFT `center=True`: 256 sampel nol sebelum t=0, FFT 512, jendela Hann simetris 400 di tengah frame, hop 160.
- Power spectrum × `mel_basis_80x257.bin`, lalu `ln(x + 2^-24)`.
- Normalisasi Welford kausal per bin, prior N0=50 (mean/var dari config). Frame dinormalisasi dengan statistik yang
  sudah memasukkan frame itu sendiri.
- Input encoder: 9 frame mel ternormalisasi dari chunk sebelumnya (nol di chunk pertama) + frame baru. Cache
  `cache_last_channel` / `cache_last_time` / `cache_last_channel_len` dibawa antar-chunk.
- Hasil rujukan Python (6 klip Qahtani 78:1–6, desktop 4 thread): 160 ms → token error 15,7%, 51 ms per langkah.
  560 ms → token error 9,6%, 84 ms per langkah. Sebagian besar kesalahan ada di kata pertama klip (Welford masih
  pemanasan).

## Mode chunk

Graph hanya mengenal mode 80 / 160 / 560 / 1120 ms (dipilih dari panjang input mel). **320 ms tidak ada.** Di
benchmark, "320 ms" berarti dua langkah 160 ms yang dijalankan berurutan setiap 320 ms. Lookahead dan akurasinya
sama dengan 160 ms, tetapi tiap tik membawa dua kali kerja.
