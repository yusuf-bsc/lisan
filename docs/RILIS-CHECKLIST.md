# Daftar periksa sebelum rilis publik

Semua butir di bawah harus beres (✅) sebelum APK dan repo dibuka untuk umum. Yang bertanda **izin** butuh jawaban
tertulis dari pemegang hak, dan simpan jawaban itu (email/PDF) di luar repo.

## 1. Lisensi dan atribusi

| Komponen | Dipakai di | Lisensi / status | Yang harus dilakukan |
| --- | --- | --- | --- |
| Model ASR Tilawi Quran FastConformer streaming (`yousifgamalo/quran-asr-onnx`) | APK (166 MB) | CC BY-NC 4.0 | [ ] Atribusi + tautan lisensi + "diubah: dikuantisasi ulang" di Tentang dan README (sudah ada). [ ] Pastikan aplikasi tetap gratis, tanpa iklan atau pembelian: NC melarang penggunaan komersial. [ ] Baca ulang kartu model untuk syarat tambahan. |
| Model tajwid Hisnlabs/tajweed-v2 + encoder tarteel-ai/whisper-base-ar-quran | APK (23 MB) | Apache-2.0 | [ ] Sertakan teks lisensi Apache-2.0 dan file NOTICE bila ada, misalnya di layar "Lisensi pihak ketiga". Atribusi sudah ada di Tentang/README. |
| Teks Utsmani, teks imla'i, tata letak halaman/baris (api.quran.com v4, Quran Foundation) | APK (juz 30), paket juz | **izin**: syarat penggunaan API QF untuk membundel dan menyebarkan ulang data | [ ] Minta izin tertulis untuk menyebarkan data ini di APK dan di paket GitHub Release. [ ] Bila ditolak: ganti sumber teks (mis. Tanzil, CC BY 3.0 dengan syarat teks tidak diubah dan atribusi) dan susun ulang tata letak halaman. |
| Audio per kata (audio.qurancdn.com/wbw) | APK (juz 30, ±18 MB), paket juz (±85% isi) | **izin**: hak atas rekaman qari dan distribusinya belum jelas | [ ] Minta izin tertulis dari QF dan, bila perlu, dari qari/pemegang rekaman. [ ] Bila tidak didapat, lihat bagian 2. |
| Font halaman QCF V2 (p001–p604) dan KFGQPC Uthmanic Script HAFS | APK, paket juz | **izin**: syarat KFGQPC (Kompleks Raja Fahd) untuk menyebarkan ulang font | [ ] Pastikan font boleh dibundel dan disebarkan ulang dalam aplikasi gratis. [ ] Atribusi sudah ada. |
| Teks Utsmani untuk model (quran.json model, asal Tanzil) | APK | CC BY 3.0 (Tanzil: teks tidak boleh diubah, wajib atribusi + tautan) | [ ] Tambahkan tautan tanzil.net di Tentang. |
| quran-transcript (obadx) | hanya alat di PC; hasilnya `tajwid30.json` dan `tajwid.json` paket | MIT | [ ] Atribusi sudah ada. Sertakan pemberitahuan MIT di "Lisensi pihak ketiga". |
| Font Inter | APK | SIL OFL 1.1 | [ ] Sertakan teks OFL. |
| ONNX Runtime, Kotlin, Compose Multiplatform, SQLDelight, kotlinx.*, AndroidX | APK | MIT / Apache-2.0 | [ ] Layar "Lisensi pihak ketiga" (bisa dihasilkan plugin lisensi Gradle). |
| EveryAyah (Husary, Qahtani), audio uji | hanya di PC (`.cache/`, `public/bench-audio/`) | tidak disebarkan | [ ] Pastikan tidak ada audio uji di APK, repo, atau Release. |
| Gambar latar Beranda (6 waktu, `design/assets/latar/` → `res/drawable-nodpi/beranda_*.jpg`) | APK (±0,5 MB) | **diisi pemilik**: asal/pembuat: ______; lisensi: ______; bukti izin: ______ | [ ] Isi asal dan lisensi. Bila gambar dibuat dengan alat AI, catat alatnya dan syarat lisensi keluarannya. [ ] Atribusi di Tentang/README bila lisensinya meminta. |
| Pustaka waktu salat adhan2 (Batoul Apps) | APK | MIT | [ ] Sertakan pemberitahuan MIT di "Lisensi pihak ketiga". |
| Daftar logat (`logat.json`), mutasyabihat, teks catatan tajwid/waqaf | APK, paket | buatan sendiri, otomatis | [ ] **Ditinjau ustadz**, lalu ubah `"status"` di `logat.json`. |

## 2. Bila izin audio tidak didapat

Audio per kata dipakai untuk suara koreksi, petunjuk level 2, dan tombol "Yang benar". Pilihan, dari yang paling
cepat:

1. **Tanpa audio:** koreksi hanya dengan tanda merah dan teks kata. Suara koreksi dan petunjuk suara dimatikan, dan
   Pengaturan menjelaskan alasannya. Paket juz mengecil ±85%.
2. **Rekaman berlisensi jelas:** cari rekaman per ayat yang lisensinya mengizinkan disebarkan ulang dan dipotong (mis.
   CC BY / CC BY-SA, atau izin tertulis qari). Potong per kata di PC dengan perataan CTC model yang sama, seperti
   `tools/make_harness.py natural_repeats`, lalu `make_juz_pack.py` memakai potongan itu. Wajib dicek dengar acak per
   juz.
3. **Rekam sendiri** bersama qari yang memberi lisensi tertulis (CC BY), per ayat, lalu dipotong seperti poin 2.

Apa pun pilihannya, catat sumber dan lisensinya di Tentang, README, dan `source` di `juzNN.json`.

## 3. Isi README (publik)

- [ ] Apa itu Lisan, untuk siapa, dan batasnya: "Lisan adalah alat bantu latihan. Penilaian bacaan tetap pada guru
      Anda." Tanpa kata "sah", "lulus", sertifikat, atau vonis tajwid.
- [ ] Fitur: murojaah Hafalan/Baca, Lancar/Ketat, catatan tajwid dan waqaf (otomatis, bisa keliru), kuis, paket juz.
- [ ] Privasi (lihat bagian 4).
- [ ] Cara membangun: JDK 17, `tools/fetch_model.py`, `tools/fetch_juz30.py`, `npm run fetch:model` (tajweed-v2),
      `tools/make_tajwid.py`, Gradle. Keystore rilis di luar repo.
- [ ] Atribusi lengkap (bagian 1) dan tautan lisensi.
- [ ] Cara melapor masalah; data/rekaman pengguna tidak pernah diminta.

## 4. Catatan privasi (aplikasi, README, formulir Data Safety Play Store)

- [ ] Penyimakan, catatan tajwid, dan semua penilaian berjalan di HP. Suara tidak pernah dikirim.
- [ ] Rekaman sesi hanya di memori untuk tombol "Bacaanmu", lalu dibuang. Tidak pernah dipakai melatih model.
- [ ] Internet hanya untuk mengunduh paket juz, saat pengguna mengetuk Unduh, dari GitHub Releases.
      `network_security_config.xml` memblokir host lain. Tidak ada analitik, iklan, atau pelaporan crash ke server.
- [ ] Data lokal: riwayat sesi, kata salah untuk diulang, dan pengaturan (SQLite di HP). Semua hilang bila aplikasi
      dihapus. `allowBackup=false`.
- [ ] Build rilis tidak menulis log sesi. Build debug menulis log JSONL dan audio sesi (`.f32`, untuk diagnosis) di
      folder aplikasi. Cek bahwa `openLog` bernilai null di build rilis.

## 5. Repo, Release, dan `base` di `packs.json`

1. [ ] Buat repo GitHub (mulai privat). Tambahkan remote, lalu push branch yang siap. **Jangan** push `.cache/`, model,
       audio, atau keystore (cek `.gitignore`).
2. [ ] Bangun paket: `tools/.venv/Scripts/python tools/make_juz_pack.py 1 2 … 29`, lalu
       `tools/make_mutasyabihat.py 1 29` dan `tools/make_juz_pack.py --mut a b` dengan a–b = juz baru saja. Juz 1–29
       sudah dirilis di `juz-v1` (628,6 MB); zip yang sudah dirilis tidak boleh dikemas ulang.
3. [ ] Buat Release, mis. tag `juz-v1`, lalu unggah `juz01.zip` … `juz29.zip` dan `manifest.json`.
4. [ ] Salin `manifest.json` ke `shared/src/commonMain/composeResources/files/packs.json`, lalu isi
       `"base": "https://github.com/<pemilik>/<repo>/releases/download/juz-v1/"` (harus `https://`, diakhiri `/`).
5. [ ] Cek host unduhan: aset Release dialihkan ke `objects.githubusercontent.com` atau
       `release-assets.githubusercontent.com`. Keduanya sudah ada di `network_security_config.xml`. Bila GitHub
       memakai host lain, tambahkan di sana (tanpa `includeSubdomains` yang lebar).
6. [ ] Paket yang sudah dirilis tidak boleh diganti isinya dengan nama yang sama, karena SHA-256 di APK lama tidak akan
       cocok. Perubahan = tag baru + `packs.json` baru.

## 6. Build rilis

- [ ] Keystore dan password di luar repo; build ditandatangani dengan keystore rilis.
- [ ] `versionCode` / `versionName` dinaikkan.
- [ ] Build rilis tanpa fitur debug: `--es feed`, `--ei step`, BenchActivity, dan overlay debug.
- [ ] Ukuran APK dicatat (sekarang ±277 MB debug). Pertimbangkan App Bundle / asset pack untuk model.

## 7. Uji akhir di HP (APK rilis, bukan debug)

- [ ] Pasang baru (bukan pembaruan): onboarding, teks privasi, izin mic.
- [ ] Pembaruan dari versi lama: riwayat sesi tetap benar (konversi id kata), tabel `review` dibuat (migrasi v2).
- [ ] Mode pesawat: murojaah juz 30 dan juz yang terpasang tetap jalan penuh.
- [ ] Unduh satu juz dari Release:
  - ukuran tampil sebelum diunduh;
  - matikan Wi-Fi di tengah unduhan, lalu ketuk Unduh lagi: unduhan dilanjutkan;
  - selesai: aplikasi memuat ulang, juz terbuka, font halaman dan suara koreksi benar.
- [ ] Coba sambungkan aplikasi ke host lain (mis. lewat proxy). Harus gagal.
- [ ] Langkah uji 1–25 di STATUS.md, di Note 9 (panas) dan satu HP lain (A52 atau lebih rendah).
- [ ] TalkBack: tombol utama, chip catatan, ringkasan terbaca.
- [ ] Sesi panjang (1 juz penuh): tidak ada jeda menumpuk, suhu, baterai.
- [ ] Hapus aplikasi: tidak ada file tersisa di penyimpanan bersama.
