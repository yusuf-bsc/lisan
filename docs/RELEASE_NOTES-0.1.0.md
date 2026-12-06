# Lisan 0.1.0 (pratinjau Juz 30)

Lisan menyimak murojaah hafalan Anda langsung di HP, tanpa internet. Kata yang terlewat atau tertukar diberi tanda,
lalu Lisan memutar bacaan qari untuk kata yang benar.

> Lisan adalah alat bantu latihan. Penilaian bacaan tetap pada guru Anda.

## Isi versi ini

- Juz 30 (An-Naba' sampai An-Nas, halaman Madinah 582–604), dengan tata letak mushaf dan font QCF.
- Mode Ketat (harakat ikut dinilai) dan Mode Lancar (hanya kata).
- Koreksi suara: Langsung, Di akhir ayat, atau Mati.
- Petunjuk tiga tingkat: huruf awal, suara kata, lalu seluruh ayat.
- Ringkasan sesi berisi tombol "Bacaanmu" dan "Yang benar".
- Jadwal murojaah sederhana dan hari beruntun, tersimpan di HP.

## Syarat

- Android 10 ke atas, HP 64-bit (arm64). HP 32-bit tidak didukung.
- Sekitar 420 MB ruang kosong: APK 248 MB, ditambah model yang disalin sekali saat pertama dibuka (166 MB).

## Batasan yang perlu Anda tahu

- Tanda salah muncul sekitar 1,7–1,9 detik setelah kata yang keliru dimulai (median di uji offline). Kata yang
  benar terbuka sekitar 0,25–0,3 detik setelah diucapkan.
- Di Mode Ketat, harakat yang keliru diberi tanda oranye (Ragu) tanpa suara koreksi.
- Matikan mode hemat baterai saat murojaah. Di HP kelas menengah lama, mode ini membuat penyimak tidak sanggup
  mengikuti bacaan.
- Earphone Bluetooth menambah jeda sekitar 0,3 detik pada suara koreksi. Pakai speaker HP atau earphone kabel.
- Kesalahan harakat belum diuji secara terukur.

## Privasi

Aplikasi tidak meminta izin internet. Suara tidak dikirim ke mana pun dan tidak dipakai untuk melatih model.

## Atribusi

Model pengenal suara Tilawi Quran ASR FastConformer (CC BY-NC 4.0, dikuantisasi ulang), teks dan audio per kata dari
Quran.com / Quran Foundation, font QCF V2 dan KFGQPC dari King Fahd Glorious Qur'an Printing Complex, font Inter
(SIL OFL 1.1), dan ONNX Runtime (MIT). Rinciannya ada di layar Tentang dan README.

## Berkas

| Berkas | SHA-256 |
| --- | --- |
| `lisan-release.apk` | `5ca76e08c25124c04c4666a2dfd2ba7fb66690bde9283ff6a94b38963188d12b` |
