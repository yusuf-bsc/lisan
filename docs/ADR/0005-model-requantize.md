# ADR 0005 · Model dikuantisasi ulang, chunk 560 ms, 4 thread

- Status: diterima (2026-12-06)

## Konteks

Benchmark native di Note 9 dengan `fastconformer_quran_streaming_int8.onnx` gagal di semua ukuran chunk
(`docs/M0-laporan.md`, "Native Note 9"). Diagnosis di desktop:

- Cache streaming bekerja: `cache_last_channel_len` naik 2→4→…→70, keluaran 2 frame per 160 ms dan 7 per 560 ms.
- Profil operator ORT (1 thread, chunk 560 ms): **`ConvInteger` memakan 58%** waktu (127 dari 220 ms). Kernel
  `ConvInteger` di ORT CPU tidak dioptimasi, sedangkan `MatMulInteger` / `DynamicQuantizeMatMul` sudah cepat.
- Note 9 (Exynos M3) tidak punya dot-product int8 (`asimddp` tidak ada di `/proc/cpuinfo`).

## Keputusan

1. Model APK = model **fp32 resmi** yang dikuantisasi ulang dengan `quantize_dynamic`, hanya untuk `MatMul`
   (int8 per-tensor). Conv tetap fp32. Skrip: `tools/requantize.py` (dipanggil oleh `tools/fetch_model.py`).
   Ukuran 166 MB (int8 asli 125 MB).
2. Chunk **560 ms**, **4 thread** ORT, tanpa pemakuan core.

| Desktop Ryzen 5600U | 1 thread 160 / 560 | 4 thread 160 / 560 | Token error (30 klip) |
| --- | --- | --- | --- |
| int8 asli | 99 / 186 ms | 54 / 88 ms | 23,8% |
| int8 MatMul saja | 57 / 71 ms | 32 / 38 ms | 23,8% |
| fp32 | 95 / 120 ms | 51 / 56 ms | 24,6% |

| Note 9, int8 MatMul saja | 160 ms | 320 ms | 560 ms |
| --- | --- | --- | --- |
| 1 thread | 267 ms (167%) | 534 (167%) | 354 (63%) |
| 2 thread | 156 (97%) | 312 (97%) | 204 (36%) |
| 4 thread | **104 (65%)** | 210 (66%) | **129 (23%)** |
| 4 thread, dipaku ke core besar | 105 (65%) | 211 (66%) | — |

- 160 ms hampir lolos (65%, batas 60%), tetapi tidak menyisakan ruang untuk UI, penyelaras, dan throttling termal.
- Pemakuan thread (`session.intra_op_thread_affinities`) tidak membantu, karena penjadwal sudah memakai core besar.

## Akibat

- Latensi deteksi bertambah: kata yang selesai diucapkan baru diproses setelah chunk 560 ms-nya penuh (rata-rata
  ±280 ms menunggu) + ±130 ms inferensi. Target ideal §6 (≤ 150 ms) tidak tercapai di Note 9. Angka sebenarnya
  ada di `docs/STATUS.md`.
- Lisensi: CC BY-NC 4.0 mengizinkan adaptasi non-komersial dengan menyebutkan perubahan. Perubahan disebut di layar
  Tentang dan README.
- Model bisa diganti nanti lewat `AcousticModel` tanpa menyentuh penyelaras.
