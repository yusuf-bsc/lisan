# ADR 0014 · Logat: arti resmi Lancar dan Ketat, pasangan huruf di JSON

- Status: diterima (2026-12-07), daftar huruf **perlu ditinjau ustadz**

## Keputusan

1. **Lancar** toleran logat Indonesia/Asia Tenggara: huruf yang makhrajnya berdekatan dianggap sama, seperti
   sebelumnya (ADR 0011).
2. **Ketat:**
   - **Makhraj kurang sempurna** (huruf terdengar sebagai pasangannya): kata ditandai Ragu tanpa suara, dengan catatan
     "perhatikan makhraj <huruf>". Catatan muncul di chip di halaman dan di ringkasan, bagian "Catatan makhraj (Ketat,
     tidak dihitung salah)".
   - **Salah dan suara** hanya bila huruf jelas berubah ke huruf di luar pasangannya (lahn jali). Ambangnya sama
     dengan Lancar (−2,5); suara tetap −7 atau bukti kuat.
   - Penyelaras di kedua mode menyamakan pasangan, sehingga salah makhraj tidak mendorong jalur ke Salah. Ketat
     membedakan diri lewat catatan dan Ragu yang lebih ketat (−4 vs −6).
   - Huruf yang tertukar dicari dengan menyejajarkan huruf yang terdengar (argmax model di segmen kata) dengan huruf
     imla'i, cocok sampai pasangan (LCS). Pasangan yang hurufnya berbeda persis menjadi catatan.
3. **`files/logat.json`:**
   - berisi pasangan huruf dan ambang ok/Salah/Ragu per mode, dengan `"status": "perlu ditinjau ustadz"`;
   - aplikasi dan harness memuatnya saat mulai (`Skeleton.close`, `Settings.session(logat)`);
   - tabel di kode hanya cadangan dan tabel untuk unit test.
4. **Pengaturan** menuliskan arti Lancar dan Ketat, dan bahwa daftar pasangannya belum ditinjau ustadz.

## Hasil

Lihat STATUS.md (harness dan Note 9).

## Batasan

- Rekaman uji kita hanya qari Arab (Qahtani, Husary), sehingga setiap catatan makhraj di sana adalah salah dengar
  model, misalnya ع Qahtani terdengar أ. Seberapa tepat catatan itu pada pembaca Indonesia belum diukur.
- Harakat belum dinilai di kedua mode.
