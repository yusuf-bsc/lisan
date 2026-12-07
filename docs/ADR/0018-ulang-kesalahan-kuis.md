# ADR 0018 · Kesalahan yang muncul lagi, kuis hafalan

- Status: diterima (2026-12-07), prioritas rendah

## Keputusan

1. **Kesalahan muncul lagi di hari berikutnya.**
   - Tabel `review` (migrasi SQLDelight `1.sqm`, skema v2) mencatat id kata QF, halaman, `streak`, dan `due` (hari
     lokal).
   - Kata yang Salah atau terlewat masuk dengan streak 0 dan jatuh tempo besok.
   - Kata itu terbaca benar pada hari jatuh temponya: streak + 1, jatuh tempo besok lagi. Sesudah 3 hari benar
     berturut-turut, kata itu keluar dari daftar. Salah lagi: kembali ke streak 0.
   - Jadwal hari ini di Beranda menaruh "Ulang kesalahan · <surat>" paling atas, berisi ayat-ayat di sekitar kata
     yang jatuh tempo (paling banyak 2 halaman).
2. **Kuis** (pilihan ketiga "Kuis" di Pilih bacaan, dari rentang yang dipilih, acak):
   - "ayat berikutnya": satu ayat ditampilkan, ayat sesudahnya dibaca dari hafalan;
   - "lanjutkan ayat": 3 kata pertama sebuah ayat (minimal 6 kata) ditampilkan, sisanya dibaca.

   Penyimakannya sama dengan murojaah biasa, termasuk tanda, suara koreksi, dan ringkasan.

## Batasan

- Perpindahan hari belum diuji di HP. Logikanya ada di penyimpanan sesi dan belum punya unit test DB.
- Kuis belum memakai daftar mutasyabihat untuk memilih ayat yang mudah tertukar.
