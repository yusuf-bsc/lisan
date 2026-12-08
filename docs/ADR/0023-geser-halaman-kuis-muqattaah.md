# ADR 0023 · Geser halaman saat murojaah, kuis yang berlanjut, huruf muqatta'ah

- Status: diterima (2026-12-08)
- Permintaan dan laporan pemilik:
  - bisa pindah halaman (mis. An-Naba ke 'Abasa) langsung dari layar murojaah;
  - kuis tidak bisa lanjut setelah ayat yang ditanyakan dibaca;
  - di Al-A'raf, baru mulai membaca sudah dikoreksi.

## Keputusan

1. **Geser halaman** (`HorizontalPager` di `MurojaahScreen`, arah RTL: geser ke kanan = halaman berikutnya, seperti
   mushaf):
   - halaman mengikuti penanda saat membaca;
   - halaman yang digeser sendiri oleh pembaca memulai sesi baru dari kata pertama halaman itu sampai akhir juznya
     (`AppState.startFromPage`, label "Hal. N");
   - sesi yang sedang menyimak disimpan seperti sesi yang selesai di sana, lalu mic langsung menyala lagi di halaman
     baru;
   - saat kuis, geser dimatikan.
   - Setiap sesi mendapat status layar sendiri (`key(m)`). Scope aplikasi diteruskan, supaya mesin sesi baru tidak ikut
     berhenti saat layar lama ditutup.
2. **Kuis:**
   - rentang sesi kuis kini dari ayat yang ditanyakan sampai akhir pilihan, jadi bacaan bisa diteruskan;
   - ringkasan sesi kuis punya tombol "Soal kuis berikutnya" (`AppState.quizRange`);
   - bug lama ikut diperbaiki: pilihan dengan satu ayat pendek (kurang dari 6 kata) membuat `startQuiz` memanggil
     dirinya sendiri tanpa henti.
3. **Huruf muqatta'ah** (kata pertama 2:1, 3:1, 7:1, 10–15:1, 19:1, 20:1, 26–32:1, 36:1, 38:1, 40–46:1, 42:2, 50:1,
   68:1) tidak pernah ditandai Salah, terlewat, atau diberi suara koreksi. Paling jauh Ragu.
   - Huruf ini dibaca sebagai nama huruf yang panjang, dan model menuliskannya tidak konsisten. Husary 7:1
     "Alif Lām Mīm Ṣād" ditulis "أَنِ مِن ص", sehingga dulu ditandai Salah.
4. **Build debug berlabel "Lisan Debug"**. Hanya build ini yang menyimpan log dan audio sesi, dan dulu pemilik tidak
   bisa membedakannya dari aplikasi rilis.
5. **Pencari posisi menolak skor kembar** (`PositionFinder.find`). Bila tempat lain yang jauh mendapat suara sebanyak
   yang terbaik, hasilnya null: tidak ada lompat dan tidak ada resync.
   - Laporan pemilik: An-Naba meloncat ke Al-Qari'ah.
   - ٱلْجِبَالُ di 78:20 dan 101:5 mendapat skor 5 = 5, dan dulu pemenangnya ditentukan urutan HashMap.

## Ukuran

- `ReplayTest`, Husary 7:1–7:6: 7:1 berubah dari Salah menjadi Ragu. Kata lain tidak berubah (53 kata benar).
- Pada Husary, "لِلْمُؤْمِنِينَ" (akhir 7:2, madd panjang) tidak ditulis model selama 7 detik, bahkan setelah dengar
  ulang. Kata itu tidak ditandai apa pun dan bacaan berlanjut. Ini keterbatasan model, dicatat saja.
- Pencari posisi, harness Lancar sebelum → sesudah:
  - lompat terdeteksi 45/46 → 45/46, dan lompat palsu di sesi panjang 0 → 0;
  - posisi baru ketemu p50 1,8 → 2,0 s, karena posisi yang ambigu menunggu bukti berikutnya;
  - Salah palsu di kasus lompat 3,4% → 3,7%, keseluruhan 1,9% → 2,0%;
  - suara palsu 0,98% → 0,95%.
  - Run pertama yang tampak "identik" ternyata masih membaca sumber lama, karena kompilasi dimulai sebelum perubahan
    tersimpan.
- An-Naba 1–40, Husary dan al-Qahtani: tanpa lompat.

## Batasan

- Geser saat menyimak menyimpan sesi yang sedang berjalan apa adanya. Kata setelah posisi terakhir tidak dihitung
  terlewat.
- Halaman di luar juz yang terpasang tidak bisa digeser (daftar halaman = halaman yang dimuat).
