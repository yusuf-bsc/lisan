# Lisan

Lisan menyimak murojaah hafalan Al-Qur'an Anda secara langsung. Kata yang terlewat atau tertukar diberi tanda, lalu
Lisan memutar bacaan qari untuk kata yang benar. Semua pengenalan suara berjalan di HP, tanpa internet.

> Lisan adalah alat bantu latihan. Penilaian bacaan tetap pada guru Anda.

Lisan gratis selamanya, tanpa iklan, tanpa langganan, dan tanpa fitur berbayar. Versi ini berisi Juz 30
(An-Naba' sampai An-Nas, halaman Madinah 582–604).

## Memasang APK (Android 10 ke atas, HP 64-bit)

1. Unduh `lisan-release.apk` dari halaman Releases.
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

Suara tidak dikirim ke mana pun. Aplikasi tidak membuat request jaringan. Rekaman sesi hanya disimpan sementara di
memori untuk tombol "Bacaanmu" di ringkasan, lalu dibuang, dan tidak pernah dipakai untuk melatih model.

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

## Membangun dari kode

Butuh JDK 17 dan Android SDK (platform 35). Aset pihak ketiga tidak disimpan di repo; buat dulu dengan skrip:

```sh
tools/.venv/Scripts/python tools/fetch_model.py    # model + re-kuantisasi
tools/.venv/Scripts/python tools/fetch_juz30.py    # data, font, audio per kata Juz 30
tools/.venv/Scripts/python tools/observe_tokens.py # ejaan kata versi model (butuh dua langkah di atas)
./gradlew :androidApp:assembleDebug
./gradlew :shared:testDebugUnitTest
```

Struktur: `shared/commonMain` (penyelaras, logika sesi, UI Compose), `shared/androidMain` (mic, pemutar koreksi,
ONNX Runtime), `androidApp` (entry point). Keputusan teknis ada di `docs/ADR/`.
