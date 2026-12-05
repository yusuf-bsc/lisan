# ADR 0001 · Model akustik untuk M0: tajweed-v2 dengan jendela geser

- Status: diterima untuk M0 (2026-12-05). **Hasil M0: tidak lolos** (lihat `docs/M0-laporan.md`). Di A52, jendela 1,0 s
  butuh 326 ms (target 60 ms). Frame non-blank di tepi jendela hanya 4–8% sama dengan output konteks penuh. Pengganti
  menunggu keputusan pemilik produk (usulan: D0 → D).
- Keputusan pemilik produk: opsi A untuk M0, opsi D sebagai rencana jangka panjang. Opsi B dan C tidak dipakai.
  Hanya model berlisensi permisif (Apache-2.0 / MIT).

## Konteks

Brief meminta model CTC fonem yang streaming (chunk 160 ms, lookahead ≤ 80 ms), int8 ≤ 30 MB, dan berjalan di
perangkat dengan ONNX Runtime Web (WebGPU utama, WASM cadangan). Hasil evaluasi 2026-12-05 (dicek langsung di
Hugging Face, bukan dari ingatan):

| Model | Ukuran | Lisensi | Streaming | Output | Catatan |
| --- | --- | --- | --- | --- | --- |
| Hisnlabs/tajweed-v2 | 23 MB int8, 83 MB fp32 | Apache-2.0 | Tidak (encoder Whisper-base, atensi penuh) | 42 simbol Quran phonetic script, frame 20 ms | Dilatih dengan input berawal dan berakhir hening (0,4 s). PER 7,0% QDAT, 2,3% qari held-out (klaim pembuat) |
| Muno459/zipformer_p-quran, Quran-Lab/zipformer_p-arabic-v3 | 73 MB int8 | NPL (tanpa keuntungan) | Ya, cache-aware | 250 unit fonem | Gated |
| Quran-Lab/TajweedFormer V4 | ±56 MB | NPL-1.3, hanya lewat SDK | Ya, konteks 160 ms | 38 token + head durasi | Jalan di iframe Quran Lab, kunci per origin, analitik selalu terkirim, tidak boleh diekstrak |
| Muno459/fastconformer-quran-streaming | 132 MB int8 | NPL | Ya, lookahead ±1 s | BPE teks, bukan fonem | Gated |
| obadx/muaalem-model-v3_2 | 2,4 GB | MIT | Tidak | Fonem multi-level | Guru (teacher) tajweed-v2 |
| obadx streaming-rnn-v0, v3-mini, w2v2-384 | — | — | — | — | Repo tanpa bobot |

## Keputusan

Pakai **Hisnlabs/tajweed-v2** sebagai *pseudo-streaming*: jendela tetap (1,0 / 1,28 / 1,6 s) digeser tiap 160 ms,
dan seluruh jendela dihitung ulang tiap langkah. Model berada di balik antarmuka `AcousticModel`
(`src/ml/acoustic-model.ts`). Antarmuka ini mengembalikan frame dengan indeks absolut, dan frame yang sama boleh
muncul lagi dengan konteks kanan lebih banyak. Dengan begitu model cache-aware (opsi D) bisa menggantikannya tanpa
mengubah penyelaras atau UI.

## Konsekuensi

- Biaya per langkah sebanding dengan panjang jendela, bukan dengan 160 ms audio baru.
- Frame di tepi kanan jendela hanya punya konteks kanan 0–80 ms, padahal model dilatih dengan konteks penuh. Seberapa
  besar perbedaannya diukur di `docs/M0-laporan.md`, dan angka itu yang menentukan ambang tanda "ragu" vs "salah".
- Normalisasi mel Whisper (`max − 8`) dihitung per jendela, sama seperti saat model dipanggil per frasa.
- Opsi D (model streaming sendiri, didistilasi dari label MIT/Apache) tetap direncanakan kalau A tidak lolos di Android.
  Distilasi dari model Quran-Lab tidak diizinkan lisensinya.

## Atribusi

tajweed-v2 © HisnLabs, Apache-2.0. Basis encoder tarteel-ai/whisper-base-ar-quran (Apache-2.0); label guru dari
obadx/muaalem-model-v3_2 (MIT); phonetizer quran-transcript (MIT).
