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
- **Mode membaca (ayat terlihat) dan peta kelemahan** belum ada, karena tidak termasuk M1.
