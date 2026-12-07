# ADR 0016 · Paket juz yang diunduh (juz 1–29), internet hanya untuk itu

- Status: diterima (2026-12-07), pilihan pemilik B

## Keputusan

1. **Isi paket** (`tools/make_juz_pack.py N`, satu zip per juz):
   - `juzNN.json`: kata mushaf, Utsmani + imla'i, token model, baris kepala, surat, dan pasangan mutasyabihat;
   - `font/pNNN.ttf`: font QCF V2 per halaman;
   - `wbw/*.ogg`: audio per kata yang dipangkas, sama seperti juz 30;
   - `tajwid.json`: rujukan catatan tajwid, ADR 0015.

   `manifest.json` mencatat ukuran dan SHA-256 tiap zip. Juz 30 tetap dibundel di APK.
2. **Unduhan:**
   - Daftar paket (`files/packs.json`: alamat rilis, ukuran, SHA-256) ikut di APK. Ukuran tampil tanpa jaringan.
   - Unduhan hanya dimulai saat pengguna mengetuk "Unduh" di tab Juz, dari GitHub Releases.
   - Unduhan yang terputus dilanjutkan (HTTP Range ke file `.part`).
   - Paket diperiksa ukuran dan SHA-256, lalu dibongkar dengan penjaga *zip slip* ke `files/juz/NN/`. Aplikasi
     memuat ulang.
   - Setelah terpasang, murojaah 100% offline: teks, font, audio koreksi, dan rujukan tajwid dibaca dari file.
3. **Jaringan:**
   - Izin `INTERNET` dipakai hanya oleh `JuzPacks.download`. `ACCESS_NETWORK_STATE` tetap dibuang.
   - `network_security_config.xml` tidak memercayai CA apa pun kecuali untuk github.com,
     objects.githubusercontent.com, dan release-assets.githubusercontent.com. Semua koneksi HTTPS lain gagal di TLS,
     dan cleartext mati.
   - Suara, rekaman, dan log tidak pernah dikirim. Tidak ada analitik.
4. **Multi-juz:**
   - `Mushaf` dan `TajwidCheck` menggabungkan juz 30 dengan paket yang terpasang, sesuai urutan baca.
   - Juz kata = (hizb + 1) / 2.
   - Font halaman dari paket lewat `LocalPageFont`, dan audio koreksi dari folder paket.
   - Penyimak dan pencari posisi bekerja di seluruh rentang yang dipilih, termasuk lintas juz.
5. **Mutasyabihat juz 1–10** (`tools/make_mutasyabihat.py`, otomatis, perlu ditinjau guru):
   - "awal": 4 kata pertama sama, dalam kelompok 2–6 ayat (rumus yang membuka lebih banyak ayat tidak dicatat);
   - "mirip": seluruh ayat mirip ≥ 0,6.

   Hasilnya 176 pasangan (121 awal, 55 mirip). Spanduk lompat ayat menandai mutasyabihat juga dari daftar ini.

## Batasan

- Rilis GitHub belum dibuat (repo belum punya remote). Selama `base` di `packs.json` kosong, tombol menampilkan
  "Belum tersedia".
- Kata 1–2 halaman pertama (Al-Fatihah) dan halaman perbatasan juz tidak dicek kelengkapan barisnya.
- Belum ada daftar mutasyabihat untuk juz 11–29.
