# ADR 0002 · Data uji, runtime ONNX, dan header isolasi (M0)

- Status: diterima (2026-12-05)

## Data uji (hanya lokal, tidak di-commit)

- Bacaan per ayat dari **EveryAyah** (everyayah.com): Juz 30, surat 78 dan 99–114, 138 ayat × 2 qari =
  276 klip (32,1 menit).
  - `Khaalid_Abdullaah_al-Qahtaanee_192kbps`: qari yang di-held-out oleh HisnLabs saat melatih tajweed-v2.
  - `Husary_64kbps`: kemungkinan termasuk data latih.
- Satu rekaman per kata dari **Quran.com / Quran Foundation** (`audio.qurancdn.com/wbw/078_001_001.mp3`), hanya untuk
  uji latensi pemutaran koreksi.
- Diunduh dan di-decode ke 16 kHz float32 oleh `tools/prepare_bench.py` ke `public/bench-audio/` (gitignored). Syarat
  pemakaian EveryAyah dan Quran.com tetap berlaku. Lisensi audio per kata untuk produk akan dicek ulang di M1 sebelum
  audio dibundel.

## Runtime

- `onnxruntime-web` 1.31.1. Jalur WASM memuat `onnxruntime-web/wasm` (runtime 14,8 MB). Jalur WebGPU memuat
  `onnxruntime-web/webgpu` (runtime asyncify 28,7 MB). Backend dipilih saat runtime, jadi pengguna jalur WASM tidak
  mengunduh runtime WebGPU.
- ORT me-resolve file `.wasm`/`.mjs`-nya sendiri dari paketnya lewat `import.meta.url`. File itu tidak ditaruh di
  `public/`, karena Vite dev menolak `import()` dari `public/`. Cara bundling untuk build produksi dan cache Service
  Worker dicek di M3.
- Model fp16 untuk WebGPU dibuat oleh `tools/export_fp16.py` (onnxconverter-common). Ada satu perbaikan manual: node
  `Cast` yang output-nya sudah bertipe fp16 tetapi atribut `to`-nya masih FLOAT.

## Header

- `Cross-Origin-Opener-Policy: same-origin` dan `Cross-Origin-Embedder-Policy: require-corp` dipasang di
  `vite.config.ts` (dev/preview) dan `vercel.json` (produksi). Keduanya dibutuhkan `SharedArrayBuffer` dan thread WASM.
- Akibatnya, semua resource lintas origin wajib membawa CORP/CORS. Ini aman karena aset (font QCF, audio, model)
  akan disajikan dari origin sendiri.
