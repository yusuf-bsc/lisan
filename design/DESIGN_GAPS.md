# DESIGN_GAPS

Hal yang belum didesain atau sengaja dibuat berbeda di aplikasi native M1 (Compose). Keputusan teknis terkait ada di
`docs/ADR/0006-audio-dan-ui.md`.

## Belum didesain, dibuat konsisten dengan paket

- **Penyimak belum siap.** Model disalin dan dimuat sekali, sekitar 5 detik. Selama itu tombol mic di kartu jadwal
  Beranda berwarna abu-abu, dan di bawah sheet tampil "Menyiapkan penyimak… N%". Layar Murojaah tidak bisa dibuka
  sebelum siap, jadi tidak perlu state loading di sana.
- **Overlay debug** (5× ketuk judul Pengaturan): teks hijau di atas latar hitam 80% di pojok kiri atas layar
  Murojaah. Isinya chunk, rute output, level mic (dBFS), kata terbaca, latensi per tahap p50/p95, dan event terakhir.
- **Label "Dijeda sebentar"** di bawah tombol mic saat suara koreksi diputar (mic digate). Baris kontrol bawah
  dinaikkan dari 112 ke 124 dp supaya label ini tidak terpotong.

## Berbeda dari desain

- **Sapaan tanpa nama.** Desain menulis "Assalamu'alaikum, Fulan", tetapi aplikasi tidak punya profil.
- **Pil "N hari beruntun"** hanya tampil kalau N > 0.
- **Baris "selesai" (centang + persentase)** di jadwal Beranda baru muncul setelah ada sesi yang selesai hari itu.
- **Nomor halaman** memakai font KFGQPC HAFS, bukan Noto Naskh Arabic.
- **"Nada pelan saat salah"** (Pengaturan → Murojaah) belum diimplementasikan. Yang ada baru "Getar saat salah".
- **Peta kelemahan** belum ada, karena tidak termasuk M1. Mode Baca ada sejak 2026-12-06 (lihat di bawah).

## Mode Baca (M1, 2026-12-06)

Mode Baca belum didesain. Dibuat dari komponen dan token yang sudah ada:

- **Pilihan Hafalan/Baca** di sheet Pilih rentang memakai komponen segmented yang sama dengan Pengaturan, tepat di
  atas tombol mulai. Pilihan terakhir disimpan.
- **Toggle di layar Murojaah:** segmented kecil (tinggi 32 dp, teks 12 sp) di tengah baris atas, di antara
  "Juz 30 · Hizb" dan nama surat. Tinggi baris atas naik dari 36 ke 40 dp.
- **Kata yang belum dibaca** tampil dengan warna `text2` (sedikit lebih redup); kata yang sudah dibaca memakai `text`.
  Penanda posisi, Ragu, Salah, terlewat, dan koreksi suara tampil sama seperti mode Hafalan.
- **Tombol Petunjuk** disembunyikan di Mode Baca. Tempatnya diganti ruang kosong selebar tombol supaya mic tetap di
  tengah.
- **Nomor ayat** selalu tampil di Mode Baca, walaupun "Sembunyikan nomor ayat" aktif, karena pengaturan itu untuk
  hafalan.

## Petunjuk saat diam

- Pengaturan → grup baru "Petunjuk saat diam (mode Hafalan)" dengan dua slider: di tengah ayat (2–8 s, default 3 s) dan
  di akhir ayat (3–10 s, default 4 s, lalu +2 s dan +3 s). Komponen slider sama dengan volume.
- Setelah ayat terakhir rentang dibaca dan diam 1,5 s, aplikasi langsung pindah ke Ringkasan tanpa petunjuk.

## Label mode (2026-12-06)

- Pengaturan → Mode default: pilihan Ketat berlabel "Ketat: makhraj & huruf (harakat belum didukung)". Kontrol
  segmented di tempat ini dibuat setinggi 64 dp dengan teks rata tengah, karena label itu tiga baris. Lancar menjadi
  default.
- Tombol di layar Murojaah tetap "Mode Ketat" / "Mode Lancar", karena ruangnya tidak cukup untuk label panjang.

## Latar Beranda per waktu (2026-12-08)

- **Varian Ashar:** ujung kubah/menara di gambar `beranda-3-ashar.jpg` menabrak pill "Waktu Ashar" (kanan bawah, di
  atas sheet jadwal). Perlu gambar yang puncak menaranya lebih rendah atau bergeser ke kiri. Sesuai HANDOFF, gambar
  tidak diubah atau digeser di kode.
- **Varian Zhuhur:** ada bulan sabit di langit siang pada `beranda-2-zhuhur.jpg`. Perlu dikonfirmasi apakah disengaja,
  dan bila tidak, diganti di gambar.
- Di Android, blur di belakang pill tanggal dan sheet jadwal tidak dipakai. Warnanya sudah cukup pekat, seperti yang
  diizinkan HANDOFF untuk Android < 12.
- Gambar disimpan ulang sebagai JPEG kualitas 90 (progresif). Total 1112 KB menjadi 498 KB, tanpa beda yang terlihat
  (PSNR ≥ 44,9 dB, SSIM ≥ 0,985).
