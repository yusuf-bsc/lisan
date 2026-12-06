# STATUS · M1 native (2026-12-06, malam)

Branch `native-m1`, belum di-push. Semua angka HP diukur di **Galaxy Note 9 (SM-N960F, Android 10)**.

## Putaran terbaru: Salah palsu ±10% → ≤ 3%

Keputusan Anda sudah diterapkan:
- **Lancar menjadi default** (instalasi baru; di HP uji sudah saya pindahkan ke Lancar).
- Label Ketat menjadi **"Ketat: makhraj & huruf (harakat belum didukung)"**.
- Harakat tidak pernah memicu Salah atau suara.

**Yang diubah (ADR 0010):**
- Kata dibandingkan dengan teks **imla'i** (QF `text_imlaei`), bukan Utsmani. Utsmani tetap untuk tampilan.
- Kedua sisi dinormalisasi dengan aturan yang sama: bentuk hamzah, ى/ي, ٱ/ا, alif khanjariyah, tatweel, dan tanda
  waqaf.
- Penyelaras bekerja pada **kerangka huruf**: satu token model boleh mencakup beberapa huruf, harakat tidak dihitung,
  dan huruf yang tidak ditulis model dilewati dengan penalti.
- **Suara koreksi** punya ambang sendiri yang jauh lebih ketat daripada tanda merah.

**Note 9: Qahtani An-Naba 1–40 (173 kata), HP dipanaskan (41–43 °C), feed real time lewat jalur aplikasi:**

| | Sebelum (sesi 3, token, Ketat) | Sesudah (huruf, Lancar) | Target |
| --- | --- | --- | --- |
| Salah palsu per kata, bacaan benar | 18/173 = **10,4%** | 1/173 = **0,6%** | ≤ 3% ✅ |
| Suara koreksi palsu per kata, bacaan benar (koreksi Langsung) | tidak terukur; di harness setiap Salah berbunyi | **0/173 = 0%** | ≤ 1% ✅ |
| Langkah dengan penanda tertinggal > 1 s | 4,7%, maks 9,5 s | **0%, maks 0,23 s** | ✅ |
| Lag pipeline p95 / maks | 359 / 472 ms | 156 / 279 ms | |
| Recall tanda: terlewat / tertukar (feed dengan 18 kesalahan sengaja) | – | **7/8 / 10/10** | ≥ 85% ✅ |
| Recall suara: terlewat / tertukar (feed yang sama, koreksi Langsung) | – | 6/8 / 7/10 | |
| Salah palsu pada feed berisi kesalahan, koreksi Mati | – | 4/155 = 2,6% | ≤ 3% ✅ |
| Salah palsu pada feed berisi kesalahan, koreksi **Langsung** | – | 20/155 = **12,9%**, suara 7/155 = 4,5% | ❌ lihat bawah |

Satu-satunya Salah palsu pada bacaan bersih adalah عَمَّ di awal sesi (klip Qahtani diawali basmalah/isti'adzah).

**Batasan yang ditemukan: barge-in.** Audio yang terekam selama koreksi berbunyi dibuang supaya suara qari tidak
terbaca sebagai bacaan Anda. Feed uji terus membaca walaupun koreksi berbunyi, sehingga kata-kata di jendela itu tidak
terdengar oleh penyelaras dan ditandai. Pembaca yang berhenti mendengarkan tidak mengalami ini, tetapi pembaca yang
terus membaca menimpa koreksi akan mengalaminya. Langkah berikutnya: frame selama barge-in diputar ulang ke penyelaras,
mengandalkan AEC untuk membuang suara qari.

**Harness (langkah 160 ms):**

| | Sebelum (token, Lancar) | Sesudah, Lancar | Sesudah, Ketat |
| --- | --- | --- | --- |
| Salah palsu sesi panjang (Qahtani + Husary, An-Naba utuh) | 6,6% | **0,3%** | 1,7% |
| Salah palsu semua kata benar | 2,0% | 1,3% | 3,1% |
| Suara palsu per kata benar | ≈ Salah palsu | **0,62%** | 0,56% |
| Recall tanda terlewat / tertukar | 96 / 88% | 98 / 91% | 98 / 95% |
| Recall suara terlewat / tertukar | – | 92 / 78% | 92 / 78% |
| Bunyi akibat ulangan (vs kontrol) | 3/40 | **0/40** | 0/40 |
| Akhir kata → terbuka p50 | 82 ms | 32 ms | 27 ms |
| Salah p50 | 1,3 s | 1,5 s | 1,5 s |
| Recall lompat ayat | 84% | **76%** ⚠️ | 76% |
| Lompat → posisi ketemu p50 | 2,1 s | **2,9 s** ⚠️ | 2,9 s |

**ق/ك (catatan uji Anda).** Sesudah perubahan, Salah palsu dengan ق/ك:
- harness Lancar: 0 dari 1 kata;
- harness Ketat: 2 dari 6 (يَذُوقُونَ, يَقُومُ), sedangkan dasarnya 23% kata;
- HP: 0 dari 1 pada bacaan bersih, 1 dari 4 pada feed kesalahan (كِذَّابًا).

Sebelum perubahan, kata dengan ك sering muncul (نَوْمَكُمْ, فَوْقَكُمْ, كَانَ, فَكَانَتْ, كَانَتْ). Penyebabnya
kemungkinan cara model memotong akhiran كُمْ dan kata كَانَ menjadi token, bukan pengucapan ق/ك. Datanya masih kecil.
Pada uji Anda berikutnya, catat kata ق/ك yang masih ditandai; log sesi mencatat apa yang terdengar.

## Ringkas putaran sebelumnya (A/B/C)

Uji membaca Anda menemukan tiga masalah. Penyebab dan hasilnya:

| Temuan Anda | Penyebab | Sekarang |
| --- | --- | --- |
| Jeda menumpuk, tanda tertinggal 2 ayat | (1) Antrean audio tanpa batas: tik 320 ms makan ±67% waktu saat HP dingin, dan > 100% saat HP hangat. (2) **Penyelaras terkunci** di state "sebelum kata pertama" dan bisa macet puluhan detik. (3) Ejaan token model berbeda dari teks Utsmani, sehingga jalur tersendat di tengah kata. | Pipeline tidak pernah tertinggal. Sejak penyelaras tingkat huruf, penanda tidak pernah > 1 s di belakang bacaan pada uji 4,6 menit (maks 0,23 s). |
| Kadang terasa ada jeda | Sama dengan di atas, ditambah tik 320 ms | Langkah 160 ms saat HP dingin: kata terbuka p50 ±90 ms (harness) |
| Lupa di akhir ayat → diam | Posisi untuk logika diam tertinggal satu kata di akhir ayat, dan petunjuk sengaja tidak diberikan di akhir ayat | Petunjuk ala guru (4 s / +2 s / +3 s) terverifikasi di HP; ayat terakhir → Ringkasan |

Log sesi Anda tidak bisa saya baca, karena APK yang Anda pakai belum punya log. Diagnosis di atas berasal dari
memutar ulang bacaan Qahtani 4,6 menit (An-Naba 1–40) **secara real time lewat jalur aplikasi yang sama** di Note 9
(`--es feed`), dan dari harness offline yang kini berisi sesi panjang.

## A. Jeda tidak boleh menumpuk

**Pipeline (ADR 0008).**
- Mic dibaca per 80 ms. `Pacer` memilih langkah inferensi 160, 560, atau 1120 ms per panggilan:
  - langkah terkecil yang muat pada kecepatan HP saat ini;
  - langkah terbesar kalau ada antrean;
  - naik ukuran setelah tertinggal 3 langkah, turun lagi kalau sudah aman.
- Mengganti ukuran langkah di tengah stream aman: kesalahan token 50,3% campuran vs 49,7%/51,4% murni.
- Unit test `PacingTest` mensimulasikan HP yang memanas 2,2× selama 140 s: lag maks < 1 s, lalu kembali ke 160 ms.

**Log sesi** (build debug, tanpa audio): satu baris JSON per langkah (lag, antrean, langkah, biaya, dBFS, noise floor,
penanda) dan per event. Lokasinya `/sdcard/Android/data/app.lisan.debug/files/sessions/`, 10 file terbaru disimpan,
dan file ditulis berkala sehingga tetap ada walau aplikasi ditutup paksa.

```sh
adb pull /sdcard/Android/data/app.lisan.debug/files/sessions .cache/sessions
tools/.venv/Scripts/python tools/session_log.py .cache/sessions/<file>.jsonl
```

**Penyelaras (ADR 0009).**
- State START tidak lagi bertahan sepanjang sesi.
- Sinkron ulang diam-diam kalau tersesat.
- Token yang tidak dikeluarkan model boleh dilewati dengan penalti.
- Ejaan kedua per kata dari model.
- Lompatan dinilai dari posisi baca sekarang.
- `AyahSpotter` mencari awal ayat dengan log-prob penuh.

**Hasil di Note 9** (feed An-Naba 4,6 menit, koreksi suara Mati, Mode Hafalan Ketat):

| | Sesi 1 (kode awal hari ini) | Sesi 2 | Sesi 3 (kode akhir) | Target |
| --- | --- | --- | --- | --- |
| Suhu baterai di akhir | 38,5 °C | 39,5 °C | 40,5 °C (perlambatan ×3,2) | |
| Langkah yang dipakai | 160 ms | 160 → 560 ms otomatis | 160 → 560 ms otomatis | |
| Lag pipeline p50 / p95 / maks | 116 / 157 / – ms | 120 / 256 / 349 ms | 245 / 359 / 472 ms | |
| Antrean maks | 80 ms | 320 ms | 400 ms | tidak menumpuk ✅ |
| Penanda > 1 s di belakang bacaan | belum diukur | 10% langkah, maks 11,5 s | **4,7% langkah, p95 0,88 s, maks 9,5 s** | tidak pernah > ±1 s ❌ |
| Lompatan posisi palsu | 10 | 0 | 0 | 0 ✅ |
| Salah palsu (173 kata dibaca benar) | 27 | 17 | 18 | |
| Akhir rentang → Ringkasan otomatis | tidak | ya | ya | ✅ |

Penanda yang masih tertinggal terjadi di kata-kata tertentu yang ejaan modelnya tidak cocok dengan dua ejaan yang
dikenal (misalnya 78:22#2, 78:40#6, 78:3#1). Di sana jalur tersendat 1–4,5 s.

**Pencari posisi ≤ 1 s: belum tercapai.** Pemulihan sesudah lompat ayat di harness: p50 ±2,0 s, p95 3,5–4,4 s audio.
Recall lompat ayat turun ke 80–84% (sebelumnya 89–97%), karena state START dulu ikut "menemukan" posisi awal.
Batas bawah dengan model ini ±1,2 s: token pertama baru keluar ±0,5 s setelah kata dimulai.

## B. Lupa di akhir ayat

- **Noise floor adaptif:** minimum level 6,4 s terakhir, dihaluskan. Suara = > floor + 10 dB. Diuji di
  `PacingTest`.
- **Di akhir ayat:**
  - diam ≥ 4 s → huruf awal ayat berikutnya;
  - +2 s → suara qari 2–3 kata awalnya;
  - +3 s → ayat ditampilkan.
- **Ayat terakhir rentang** + diam 1,5 s → langsung ke Ringkasan.
- **Ambang** diatur di Pengaturan → "Petunjuk saat diam": tengah ayat 2–8 s, akhir ayat 3–10 s.
- **Di tengah ayat** tetap 3/6/9 s, tetapi kini memakai noise floor.
- **Terverifikasi di HP:** feed An-Naba 1–5 lalu diam → huruf "أ", lalu ayat 6 tampil. Suara petunjuk 2 tidak bisa
  saya dengar dari jarak jauh; jadwalnya teruji di unit test (`ayahEndWaitsThenHintsLikeATeacher`).
- **Bug yang diperbaiki:** di akhir ayat, posisi untuk logika diam tertinggal satu kata, sehingga koreksi "Di akhir
  ayat" baru keluar ketika ayat berikutnya mulai dibaca.

## C. Mode Baca

- Pilihan Hafalan/Baca ada di sheet Pilih rentang dan di baris atas layar Murojaah (bisa diganti di tengah sesi).
- Di Mode Baca:
  - semua kata terlihat; yang belum dibaca sedikit lebih redup;
  - penanda posisi, Ragu/Salah, koreksi suara, ulangan, dan lompat sama dengan Hafalan;
  - petunjuk dan tombolnya hilang;
  - nomor ayat tampil.
- Ringkasan sama. Terverifikasi di HP (screenshot). Selisih desain dicatat di `design/DESIGN_GAPS.md`.

## Harness offline (§8)

Isi harness:
- 326 kasus sintetis;
- 40 ayat natural;
- 40 ulangan natural + 40 kontrol;
- 2 sesi panjang (An-Naba utuh, Qahtani + Husary).

Angka terkini ada di tabel "Putaran terbaru" di atas. Jalankan ulang dengan `:shared:testDebugUnitTest --rerun`. Hasil
per set ada di `.cache/harness*/report.txt`, termasuk daftar kata Salah palsu sesi panjang dan porsi ق/ك.

## Yang belum atau tidak pasti

- **Barge-in:** membaca menimpa koreksi yang sedang berbunyi membuat kata-kata di jendela itu tidak terdengar oleh
  penyelaras (uji feed: Salah palsu 12,9% dengan koreksi Langsung, 2,6% dengan koreksi Mati).
- **Lompat ayat:** recall turun ke 76%, dan pemulihan posisi p50 2,9 s (sebelumnya 84%, 2,1 s).
- **Harakat** tidak dinilai di mode mana pun (label Ketat menyatakannya).
- **Uji ini memakai rekaman**, bukan mic sungguhan: satu qari (Qahtani), satu surat. Kesalahan di feed dibuat dengan
  memotong audio.
- Ambang noise floor +10 dB belum diuji di ruangan sungguhan.
- Lisensi audio per kata belum dikonfirmasi. iOS belum dikompilasi. UI belum 60 fps.

## Catatan lingkungan

- **Keystore rilis:** `%USERPROFILE%\.lisan\lisan-release.jks` + `signing.properties` di folder yang sama. **Backup.**
- **Unit test Gradle** dijalankan dari `subst L:` (karena apostrof di path). Harness diulang dengan `--rerun`.
- **Membuat aset dan harness:**
  1. `fetch_model.py`, lalu `fetch_juz30.py`, lalu `observe_tokens.py`.
  2. `make_harness.py`, lalu `make_harness.py natural` dan `make_harness.py long`.
  3. Set 160 ms dibuat dengan `LISAN_CHUNK_MS=160`.
- **Feed debug (uji tanpa mic):** push file float32 16 kHz ke folder aplikasi, lalu
  `adb shell am start -n app.lisan.debug/app.lisan.android.MainActivity --es feed /sdcard/Android/data/app.lisan.debug/files/<file>.f32`.
- Model fp32 (459 MB) dan `feed.f32` masih ada di folder aplikasi debug di HP (untuk uji). Hapus dengan
  `adb shell rm /sdcard/Android/data/app.lisan.debug/files/fp32.onnx`.
- Battery Saver di Note 9 masih mati. `svc power stayon` sudah dikembalikan.
- Junction `D:\lisan-ws` masih ada; hapus dengan `rmdir D:\lisan-ws`.

## Daftar uji dengan membaca sungguhan (Note 9)

Siapkan: Battery Saver mati, layar menyala, speaker HP. Nyalakan overlay debug (ketuk judul Pengaturan 5×). Setelah
uji, tarik log sesi (perintah di atas) dan kirimkan ke saya bersama hasil centangnya.

**Putaran terbaru (Salah palsu)**
- [ ] **Bacaan benar, satu surat, Mode Lancar, koreksi Langsung.** Hitung tanda merah dan suara koreksi. Target: merah
      ≤ 3 per 100 kata, suara ≤ 1 per 100 kata.
- [ ] **Kata dengan ق/ك.** Catat setiap kata ق/ك yang masih ditandai (log mencatat apa yang terdengar).
- [ ] **Lewati satu kata** dan **ganti satu kata** di beberapa ayat. Tanda merah harus muncul; suara koreksi untuk
      sebagian besarnya.
- [ ] **Barge-in.** Saat koreksi berbunyi, terus membaca. Catat apakah kata-kata sesudahnya ikut ditandai (batasan
      yang sudah diketahui).
- [ ] **Ketat vs Lancar.** Bacaan yang sama di kedua mode. Ketat boleh sedikit lebih banyak merah, tetapi tidak karena
      harakat.

**A. Jeda**
1. [ ] **Sesi panjang.** Baca satu surat penuh (±5 menit) dengan HP yang sudah hangat. Penanda tidak boleh tertinggal
       lebih dari ±1 detik. Overlay: `antrean p95` < 600 ms; "langkah" boleh naik ke 560 saat panas.
2. [ ] **Lompat.** Dari ayat 3 langsung ke ayat 20. Catat berapa detik sampai penanda pindah.
3. [ ] **Ulangan.** Jeda napas lalu ulang 2–4 kata, 10 kali. Catat berapa kali ada suara koreksi.

**B. Lupa di akhir ayat**

4. [ ] Diam di akhir ayat: ±4 s huruf awal ayat berikutnya, ±6 s suara qari 2–3 kata awalnya, ±9 s ayatnya tampil.
       Jeda napas biasa (1–2 s) tidak memicu apa pun.
5. [ ] Diam di tengah ayat: petunjuk setelah ±3 s, **juga di ruangan yang agak bising** (kipas/AC). Catat "derau" di
       overlay.
6. [ ] Ubah ambang di Pengaturan → "Petunjuk saat diam" dan pastikan waktunya ikut berubah.
7. [ ] Selesaikan ayat terakhir rentang lalu diam: Ringkasan muncul sendiri, tanpa petunjuk.

**C. Mode Baca**

8. [ ] Pilih "Baca" di Pilih rentang: semua kata terlihat, penanda mengikuti bacaan, tombol Petunjuk tidak ada.
9. [ ] Ganti Hafalan ↔ Baca di tengah sesi (baris atas): kata yang belum dibaca tersembunyi/terlihat lagi tanpa
       mengganggu penyimakan.
10. [ ] Di Mode Baca, lewati satu kata: tetap ditandai terlewat (dan berbunyi kalau koreksi suara Langsung).

**Dari daftar sebelumnya (masih berlaku)**

11. [ ] Kata terlewat dan kata tertukar ditandai, dan suara qari diputar dengan koreksi Langsung.
12. [ ] Loopback: diam saat koreksi berbunyi. Kata berikutnya tidak boleh terbuka.
13. [ ] Barge-in: lanjut membaca saat koreksi berbunyi. Suara berhenti halus.
14. [ ] Ringkasan: "Bacaanmu" dan "Yang benar" berbunyi.
15. [ ] Bandingkan Ketat vs Lancar pada bacaan yang benar: hitung tanda merah per halaman.
