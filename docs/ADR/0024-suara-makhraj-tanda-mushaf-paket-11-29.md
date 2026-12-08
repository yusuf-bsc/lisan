# ADR 0024 · Tanda ع/۩/waqaf, paket juz 11–29 (suara koreksi makhraj: diukur, tidak dipakai)

- Status: diterima (2026-12-08)
- Laporan dan permintaan pemilik:
  - sengaja salah makhraj di beberapa ayat, tetapi tidak ada suara koreksi;
  - tanda waqaf tidak terlihat atau sedikit sekali, tanda ع (akhir ruku') dan tanda sajdah belum ada;
  - paket juz 11–29 dirilis ke GitHub.

## Keputusan

1. **Suara koreksi untuk Salah makhraj di Ketat: diukur, lalu tidak dipakai** (keputusan pemilik, 2026-12-08). Suara
   tetap hanya untuk bukti kuat (ADR 0010, 0013): skor < −7, kata tidak cocok sama sekali, atau kata terlewat.
   - Yang diukur: di Ketat, Salah yang hurufnya terdengar sebagai pasangan makhrajnya (`makhrajSlips`: ذ→ز, ح→ه,
     ط→ت, dan pasangan lain di logat.json) ikut bersuara.
   - Pemilik memilih tidak menaikkan suara palsu (0,98% → 1,01%). Salah makhraj tetap ditandai merah, tanpa suara.
   - Sesi An-Naba pemilik (15.37) mencatat 3 Salah (78:3 ٱلَّذِى, 78:18 يُنفَخُ, 78:22 لِّلطَّـٰغِينَ), semuanya kata
     dengan huruf berpasangan makhraj. Rekamannya hilang (butir 4), jadi bunyinya tidak bisa diperiksa.
   - Lancar tidak berubah: di sana pasangan itu dianggap satu huruf.
2. **Tanda di halaman:**
   - **ع** di atas nomor ayat yang mengakhiri ruku'. Tanda ini dari Mushaf Standar Indonesia; Mushaf Madinah tidak
     mencetaknya. Sumbernya `ruku_number` Quran Foundation.
   - **۩** di atas nomor ayat sajdah (15 ayat, `sajdah_number`). Glyph QCF sudah menggambar ۩ kecil dan garis di atas
     kata sajdah, tetapi hanya di mode Baca.
   - Keduanya ada di `files/marks.json` (`tools/make_marks.py`) yang dibundel di APK, sehingga paket juz 1–10 yang
     sudah dirilis juga mendapatkannya tanpa diganti. Tanda diletakkan di atas nomor ayat, tidak menambah lebar baris.
   - **Waqaf di mode Hafalan:** kata yang masih tertutup tetap menampilkan tanda waqafnya (صلى، قلى، ج، لا، م، ∴) di
     atas kotak. Glyph QCF hanya membawa tanda itu saat kata terlihat. Tanda berhenti tidak membocorkan teks.
   - Jumlah tanda waqaf tetap mengikuti Mushaf Madinah, yang memang lebih sedikit daripada Mushaf Standar Indonesia
     dan tidak pernah memberi tanda di akhir ayat. Tanda waqaf Mushaf Standar Indonesia tidak ditambahkan: datanya
     tidak tersedia dari Quran Foundation, dan mencampur dua sistem tanda dalam satu halaman tidak sesuai mushaf mana
     pun.
3. **Paket juz 11–29** dibangun dengan `make_juz_pack.py` dan diunggah ke rilis `juz-v1` dengan nama baru.
   - Mutasyabihat dihitung untuk juz 1–29, tetapi `--mut 11 29` hanya mengemas ulang juz 11–29. Zip juz 1–10 yang
     sudah dirilis tidak boleh berubah, karena SHA-256-nya tertanam di APK lama.
4. **Log debug tidak lagi terhapus oleh geser halaman.** Dulu setiap layar murojaah membuat file log saat dibuka dan
   hanya 9 file terakhir yang disimpan. Sembilan geseran halaman menghapus rekaman uji pemilik. Kini file dibuat saat
   baris pertama ditulis (mic mulai), dan yang disimpan 20 sesi terakhir (.jsonl dan .f32).

## Ukuran

Harness Ketat untuk butir 1 (tidak dipakai). "Sebelum" adalah kode sebelum ADR 0023 butir 5; "sesudah" berisi butir 1 ditambah penolakan skor
kembar (ADR 0023 butir 5). Efek butir 5 saja terlihat di Lancar: suara palsu 0,98% → 0,95%, Salah palsu 1,9% → 2,0%.

| | sebelum | sesudah |
|---|---|---|
| Suara pada kata yang salah (subst) | 41/60 | 48/60 |
| Suara pada skip | 55/60 | 55/60 |
| Suara palsu | 0,98% | 1,01% |
| Salah palsu | 1,9% | 2,0% |
| Lompat terdeteksi | 45/46 | 45/46 |

Harness ini deterministik: dua run berturut-turut pada kode yang sama memberi laporan yang sama persis.
