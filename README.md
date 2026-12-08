<img src="design/assets/ikon/lisan-ikon-512.png" width="96" alt="Ikon Lisan">

# Lisan

Lisan menyimak murojaah hafalan Al-Qur'an Anda secara langsung. Kata yang terlewat atau tertukar diberi tanda, lalu
Lisan memutar bacaan qari untuk kata yang benar. Semua pengenalan suara berjalan di HP, tanpa internet.

> Lisan adalah alat bantu latihan. Penilaian bacaan tetap pada guru Anda.

Lisan gratis selamanya, tanpa iklan, tanpa langganan, dan tanpa fitur berbayar. Juz 30 (An-Naba' sampai An-Nas,
halaman Madinah 582–604) sudah ada di aplikasi. Juz 1–29 bisa diunduh dari dalam aplikasi (Pilih bacaan → Juz).

## Fitur

- Murojaah **Hafalan** (kata terbuka saat dibaca) atau **Baca** (teks terlihat), dan **Kuis** (ayat berikutnya,
  lanjutkan ayat).
- Tanda untuk kata yang terlewat atau tertukar, suara qari untuk kata yang benar, dan petunjuk bertahap saat lupa,
  termasuk saat mengulang-ulang akhir ayat.
- Mode **Lancar** (toleran logat Indonesia/Asia Tenggara) dan **Ketat** (catatan makhraj, tanpa suara).
- Catatan tajwid dan waqaf per ayat di ringkasan. Otomatis, bisa keliru, dan tidak menggantikan guru.
- Kesalahan muncul lagi di jadwal hari berikutnya sampai 3 kali benar berturut-turut.
- Layar depan mengikuti waktu salat kota Anda (dihitung di HP, metode Kemenag RI).

## Memasang APK (Android 10 ke atas, HP 64-bit)

1. Unduh `lisan-<versi>.apk` dari halaman Releases.
2. Buka file itu di HP. Kalau muncul peringatan, izinkan **Instal aplikasi tidak dikenal** untuk aplikasi yang Anda
   pakai membuka file (misalnya Chrome atau File Manager): *Setelan → Aplikasi → (aplikasi itu) → Instal aplikasi
   tidak dikenal*.
3. Buka Lisan, izinkan mikrofon, lalu tunggu persiapan penyimak selesai (sekali saja, sekitar 170 MB di
   penyimpanan HP).

Saran pemakaian:
- Pakai speaker HP atau earphone kabel. Earphone Bluetooth menambah jeda sekitar 0,3 detik pada suara koreksi.
- Matikan mode hemat baterai saat murojaah. Dalam mode hemat, HP kelas menengah lama bisa tidak sanggup menyimak
  secara real-time.

## Privasi

Suara tidak dikirim ke mana pun. Semua pengenalan suara dan penilaian berjalan di HP. Rekaman sesi hanya disimpan
sementara di memori untuk tombol "Bacaanmu" di ringkasan, lalu dibuang, dan tidak pernah dipakai untuk melatih model.

Internet hanya dipakai untuk mengunduh paket juz, saat Anda mengetuk Unduh, dari GitHub Releases repo ini. Aplikasi
tidak memercayai host lain (`network_security_config.xml`). Tidak ada analitik, iklan, atau pelaporan crash. Riwayat
sesi dan pengaturan tersimpan di HP saja dan hilang bila aplikasi dihapus.

## Atribusi

- **Model pengenal suara:** Tilawi Quran ASR FastConformer, versi streaming (`yousifgamalo/quran-asr-onnx`), lisensi
  [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/). Perubahan: model fp32 resmi dikuantisasi ulang
  (hanya MatMul ke int8) supaya lebih cepat di HP (`tools/requantize.py`).
- **Teks, tata letak mushaf, dan audio per kata:** Quran.com / Quran Foundation (api.quran.com, audio.qurancdn.com).
  Teks Utsmani untuk model: Tanzil.
- **Font mushaf QCF V2 dan KFGQPC Uthmanic Script HAFS:** King Fahd Glorious Qur'an Printing Complex.
- **Font antarmuka Inter:** Rasmus Andersson, SIL Open Font License 1.1.
- **Model catatan tajwid:** Hisnlabs/tajweed-v2 (int8), lisensi [Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0),
  dipakai tanpa perubahan. Encoder dasarnya tarteel-ai/whisper-base-ar-quran (Apache-2.0).
- **Teks fonetik rujukan tajwid:** dibuat di PC dengan `quran-transcript` (obadx, MIT) lewat `tools/make_tajwid.py`.
- **ONNX Runtime:** Microsoft, lisensi MIT.
- **Waktu salat:** adhan2 (Batoul Apps), lisensi MIT.
- **Logo:** pemilik proyek. **Ilustrasi latar layar depan:** aset desain proyek; keterangan asal dan lisensinya
  menyusul.

## Membangun dari kode

Butuh JDK 17 dan Android SDK (platform 35). Aset pihak ketiga tidak disimpan di repo; buat dulu dengan skrip:

```sh
tools/.venv/Scripts/python tools/fetch_model.py    # model + re-kuantisasi
tools/.venv/Scripts/python tools/fetch_juz30.py    # data, font, audio per kata Juz 30
tools/.venv/Scripts/python tools/observe_tokens.py # ejaan kata versi model (butuh dua langkah di atas)
npm run fetch:model                                 # tajweed-v2 ke public/models/
tools/.venv/Scripts/python tools/make_tajwid.py    # rujukan catatan tajwid + salin model tajwid ke aset
./gradlew :androidApp:assembleDebug
./gradlew :shared:testDebugUnitTest
```

Paket juz untuk Release: `tools/make_juz_pack.py 1 2 … 10`, `tools/make_mutasyabihat.py 1 10`, lalu
`tools/make_juz_pack.py --mut`. Unggah `.cache/packs/juzNN.zip` ke Release, lalu isi `base` di
`shared/src/commonMain/composeResources/files/packs.json` (lihat `docs/RILIS-CHECKLIST.md`).

APK rilis ditandatangani dengan keystore di luar repo (`~/.lisan/signing.properties`):
`./gradlew :androidApp:assembleRelease`.

Struktur: `shared/commonMain` (penyelaras, logika sesi, UI Compose), `shared/androidMain` (mic, pemutar koreksi,
ONNX Runtime), `androidApp` (entry point). Keputusan teknis ada di `docs/ADR/`, status dan hasil uji di
`docs/STATUS.md`.

## Lisensi

Kode Lisan berlisensi [Apache-2.0](LICENSE). Komponen pihak ketiga memakai lisensinya masing-masing (lihat
[NOTICE](NOTICE) dan Atribusi di atas). Model pengenal suara berlisensi CC BY-NC 4.0, jadi Lisan, dan turunan apa pun
yang memakai model itu, tidak boleh dipakai secara komersial.
