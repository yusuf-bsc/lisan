# ADR 0012 · Tersendat di akhir ayat, langkah minimal 560 ms

- Status: diterima (2026-12-07)

## Konteks

- Uji membaca sungguhan: saat lupa awal ayat berikutnya, pembaca biasanya mengulang 1–3 kata terakhir atau bergumam,
  bukan diam. Petunjuk akhir ayat hanya muncul setelah 4 s **sunyi** dan diblokir selama `repeating`, jadi petunjuk
  tidak pernah datang dan penanda tetap di kata yang diulang.
- A52, rekaman yang sama: langkah 160 ms memberi Salah palsu 3,9% dan suara lebih lambat; langkah 560 ms 1,9%
  (STATUS.md).

## Keputusan

1. **Langkah minimal 560 ms di semua HP.** Warm-up hanya mengukur 560 dan 1120 ms; Pacer memilih di antara keduanya.
2. **Tersendat di akhir ayat.** Kata terjauh yang dibaca (`front`) adalah akhir ayat dan ayat berikutnya belum dimulai.
   Petunjuk 1 (huruf awal) muncul bila salah satu terpenuhi:
   - sunyi ≥ 4 s (seperti sebelumnya);
   - bicara ≥ 3 s tanpa satu kata pun terbaca bersih, dihitung setelah pembaca sempat diam sekali sesudah akhir ayat
     (madd panjang di kata terakhir tidak ikut terhitung);
   - mengulang kata-kata ayat itu ≥ 2 kali.
3. **Naik level** (suara qari 2–3 kata awal, lalu tampilkan ayat) +2 s dan +3 s sesudah petunjuk sebelumnya, selama
   masih tersendat: tidak ada kata bersih sejak petunjuk itu, atau ada putaran ulang baru. Membaca ulang ayat dengan
   lancar tidak dihitung tersendat. Jam dihitung dari akhir suara qari.
4. **Penyelaras:** dari dalam pengulangan ayat yang sudah selesai dibaca, kata pertama ayat berikutnya boleh langsung
   menyusul kata mana pun (penalti 2). Penanda pindah begitu huruf pertamanya terdengar.
5. **Harness:** sesi satu surat penuh hanya tahu waktu akhir ayat, dan klip qari membawa sunyinya sendiri. Bicara di
   sesi itu kini diambil dari level audio per 80 ms lewat `NoiseFloor` aplikasi (ruang −60 dBFS). Sebelumnya seluruh
   klip dianggap bicara, sehingga aturan sunyi tidak pernah teruji di sana. Pembuat harness kini memakai ulang id kasus
   yang dibangun ulang, sehingga tidak menimpa `.bin` kasus lain.

## Hasil (harness 560 ms, Lancar)

| | Sebelum | Sesudah |
| --- | --- | --- |
| Petunjuk di 2 sesi satu surat (bacaan benar) | 0 | 0 |
| Bunyi di ulangan alami / kontrol jeda | 0/40, 0/40 | 0/40, 0/40 |
| Salah palsu, recall terlewat/tertukar, lompat | 2,0%, 96/95%, 97% | sama |
| Bunyi di ulangan sintetis | 7/60 | 12/60 |

Kenaikan di ulangan sintetis adalah artefak harness. Untuk kata yang diulang dari klip yang sama, model hanya menulis
blank (20 dari 118 frame berisi huruf), sehingga ulangan itu tampak seperti gumaman. Ulangan alami tidak terpengaruh.

## Batasan

- Gumaman yang energinya di bawah lantai derau +10 dB tidak terhitung bicara. Untuk kasus itu berlaku aturan sunyi 4 s.
- Naik level saat pembaca baru mulai mengucap kata pertama ayat berikutnya (sebelum model menulis hurufnya,
  ±0,5 s) masih bisa terjadi.
