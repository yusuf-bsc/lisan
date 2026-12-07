# ADR 0013 · Buka optimis, kecepatan koreksi suara

- Status: diterima (2026-12-07)

## Keputusan

1. **Buka optimis.** Kata ditampilkan begitu 2 huruf pertamanya cocok bersih (rata-rata goodness ≥ −0,5; satu huruf
   yang dilewati sudah di bawah itu), sebelum kata selesai diputuskan. Kalau ternyata Ragu, Salah, atau terlewat, kata
   itu ditarik kembali (`WordRetracted`) dan diberi tanda yang sesuai. Kalau terjadi lompat ayat, kata itu disembunyikan
   lagi. Kata 1–2 huruf tidak berubah, karena terbuka bersamaan dengan konfirmasi.
2. **Kecepatan koreksi suara** (Pengaturan):
   - Hati-hati (default): suara hanya untuk bukti kuat (ADR 0010).
   - Cepat (mengikuti tanda merah): setiap tanda merah berbunyi (`soundScore` = ambang Salah).

## Hasil (harness 560 ms)

| | Lancar | Ketat |
| --- | --- | --- |
| Kata selesai → tampil, p50 / p95 (sebelumnya 235 / 1050 ms) | −55 / 822 ms | −71 / 636 ms |
| Kata benar yang dibuka lalu ditarik kembali | 0,7% dari 2254 | 2,1% dari 2247 |
| Kata salah yang sempat dibuka | 12, semua ditarik | 7, semua ditarik |
| Salah palsu | 2,0% (tetap) | 3,2% (tetap) |

| Suara, Lancar | Hati-hati | Cepat |
| --- | --- | --- |
| Suara palsu per kata benar | 0,98% | 2,24% |
| Recall suara terlewat / tertukar | 55/60, 43/60 | 59/60, 57/60 |
| Awal kesalahan → bunyi, p50 / p95 | 1,59 / 4,33 s (n=97) | 1,65 / 4,56 s (n=115) |

**Rincian jeda kesalahan → suara** (p50, Hati-hati):

| Bagian | Waktu |
| --- | --- |
| Model menulis huruf pertama dari yang diucapkan | 614 ms |
| Penyelaras memutuskan | 560 ms |
| Ambang suara | 0 ms |
| Menunggu potongan 560 ms + inferensi | 449 ms |

Ambang tidak menambah jeda, karena suara yang berbunyi keluar bersamaan dengan tanda merah. Cepat hanya menambah
kesalahan yang berbunyi. Kesalahan tambahan itu termasuk yang lambat diputuskan, sehingga p50-nya justru sedikit naik.
Jeda ±3 s di HP berasal dari tiga bagian lain: model, bukti penyelaras (kata sesudahnya harus mulai terdengar), dan
pipa (potongan + inferensi + antrean di HP yang panas).

## Batasan

- Kata yang dibuka lalu ditarik kembali terlihat berkedip.
- Cepat melewati target suara palsu ≤ 1%.
