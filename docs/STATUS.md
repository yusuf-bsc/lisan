# STATUS · M1 native (2026-12-08)

Repo publik https://github.com/yusuf-bsc/lisan (branch `main` dan `native-m1`). Angka HP diukur di **Galaxy Note 9
(SM-N960F, Android 10)**, kecuali bagian A52.

## Rilis 0.1.1 (2026-12-08)

- Tag `v0.1.1` di `main`, APK `lisan-0.1.1.apk`. Isinya ADR 0021–0024, dan juz 1–29 bisa diunduh.

## Putaran 2026-12-08 petang: tanda ع/۩/waqaf, paket juz 11–29 (ADR 0024)

- **Suara koreksi makhraj (Ketat): tidak dipakai.** Laporan: sengaja salah makhraj, tetapi tidak ada suara. Sesi
  An-Naba pemilik mencatat 3 Salah (78:3, 78:18, 78:22), tetapi suara hanya untuk skor < −7. Membunyikan Salah
  makhraj diukur (suara pada kata salah 41/60 → 48/60, suara palsu 0,98% → 1,01%). Pemilik memilih tidak menaikkan
  suara palsu, jadi perubahan itu dibatalkan.
- **Tanda halaman:**
  - ع di atas nomor ayat akhir ruku' (558 ruku');
  - ۩ di atas 15 ayat sajdah;
  - tanda waqaf Madinah tetap tampil di atas kata yang tertutup di mode Hafalan.
  - Jumlah tanda waqaf mengikuti Mushaf Madinah; tanda waqaf Mushaf Standar Indonesia tidak ditambahkan.
- **Paket juz 11–29** dibangun dan diunggah ke rilis `juz-v1`. `packs.json` di APK diperbarui. Ayat 37:130 (إِلْ
  يَاسِينَ, satu kata mushaf berisi spasi) membuat token model tidak cocok, lalu diperbaiki di `word_records`.
- **Log debug:** rekaman uji pemilik pukul 15.34–15.37 terhapus oleh 9 geseran halaman (dulu yang disimpan hanya 9
  file terakhir). Kini file dibuat saat mic mulai, dan yang disimpan 20 sesi.

## Putaran 2026-12-08 sore: geser halaman, kuis berlanjut, muqatta'ah (ADR 0023)

- **Geser halaman** di layar murojaah, seperti mushaf (kanan = halaman berikutnya). Halaman yang digeser memulai sesi
  dari halaman itu sampai akhir juznya. Kalau sedang menyimak, sesi lama disimpan dan mic langsung menyala lagi.
- **Kuis:** bacaan bisa diteruskan setelah ayat yang ditanyakan, dan ringkasan punya tombol "Soal kuis berikutnya". Bug
  rekursi tanpa henti pada pilihan berisi satu ayat pendek ikut diperbaiki.
- **Huruf muqatta'ah** tidak pernah Salah atau diberi suara (Husary 7:1 dulu Salah, sekarang Ragu).
- **Build debug berlabel "Lisan Debug"**: pemilik menguji di aplikasi rilis, yang tidak menyimpan log maupun audio.
- **Belum ada rekaman** untuk dua laporan:
  - "di awal suara tidak terbaca, kemudian bisa";
  - "berhenti karena lupa, lalu tidak dilanjutkan". Aplikasi rilis pemilik sedang di mode Baca, dan di mode itu
    petunjuk memang mati.
- **An-Naba meloncat ke Al-Qari'ah** (laporan pemilik, aplikasi rilis, tanpa rekaman):
  - Penyebab: pencari posisi memberi ٱلْجِبَالُ (78:20 dan 101:5) skor kembar 5 = 5, dan pemenangnya ditentukan urutan
    HashMap. Kembar serupa: جَهَنَّمَ, أَفْوَاجًا, ٱلسَّمَـٰوَٰتِ.
  - Perbaikan: bila tempat lain yang jauh sama cocoknya, posisi tidak dipindah.
  - Harness Lancar: lompat 45/46 tetap dan lompat palsu 0. Posisi baru ketemu p50 1,8 → 2,0 s. Salah palsu 1,9% →
    2,0%.
  - Husary dan al-Qahtani An-Naba 1–40: tanpa lompat (170 dan 173 kata Benar).

## Putaran 2026-12-08 siang: 5 laporan bug (ADR 0021)

| Laporan | Penyebab | Perbaikan |
| --- | --- | --- |
| 1. Unduhan juz sering gagal | Status unduhan disimpan di baris daftar. Begitu baris tergulir, sheet ditutup, atau aplikasi dimuat ulang, tombol Unduh muncul lagi. Ketukan kedua menulis `.part` yang sama dua kali, dan hasilnya gagal checksum/ukuran. | `Downloads` tingkat proses, satu unduhan per juz, lanjut otomatis 5× bila koneksi putus, muat ulang setelah semua selesai dan hanya di Beranda |
| 2. Sesudah ±3 ayat koreksi berhenti, lalu menyambung | (a) **Penyebab utama di Note 9 pemilik:** memori encoder streaming menahan keluaran (78:5 setelah 78:4: 14,5 s tanpa huruf, padahal huruf yang benar ada tepat di bawah blank), lihat bagian berikut. (b) Di HP dengan batas waktu layar 30 s, layar mati dan mikrofon hanya memberi sunyi. Note 9 pemilik: 10 menit. | (a) Penjaga kebutaan + dengar ulang (ADR 0022). (b) `FLAG_KEEP_SCREEN_ON` selama layar murojaah terbuka. Catatan tajwid kini 1 thread berprioritas latar. |
| 3. Kata pertama selalu Salah | (a) sunyi digital ±1,1 s di awal merusak normalisasi; (b) model sering kehilangan huruf di awal aliran ("عَمَّ" → "أَ"). An-Naba, yang disarankan Beranda, dimulai dengan "عَمَّ". | Sunyi digital tidak masuk statistik; langkah 1120 sampai ±2 s suara; kata pertama yang hanya kehilangan huruf menjadi Ragu |
| 4. Logat Indonesia/Asia Tenggara | Pasangan خ, غ, ش, ف belum ada | `logat.json` + خ→ه, غ→ك, ش→س, ف→ب; teks Pengaturan dibuat dari daftar itu |
| 5. Merekam lama, real time | Sama dengan butir 2; rekaman sesi juga tersimpan dua kali di memori saat sesi selesai | Layar menyala; potongan rekaman dilepas saat disalin |

- **Ukuran (PC):**
  - kata pertama tidak terdengar utuh 16,3% → 7,2% (276 awal ayat);
  - FeedTest bersih: Salah palsu 1 → 0 dari 173;
  - harness: Salah palsu 2,0% → 1,9%, deteksi tetap; harga logat: 2 dari 60 kata pengganti tidak lagi dibunyikan
    (rincian di ADR 0021).
- **Tes:** 37 unit test lulus (baru: `DownloadsTest`, `PacingTest.openingUsesTheLargestStep`,
  `SessionTest.firstWordWithLettersMissingIsRagu…`). Fixture frontend dibuat ulang dengan `stream_ref.py fixture`.
- **Build debug** sekarang menyimpan audio sesi (`files/sessions/<tanggal>.f32`). Ambil bersama log-nya dengan
  `adb pull /sdcard/Android/data/app.lisan.debug/files/sessions`.
### Lanjutan, uji di Note 9: penjaga kebutaan model (ADR 0022)

- **Bukti:**
  - log sesi bacaan pemilik (7–8 Des) macet tepat di akhir ayat: Al-Fatihah 1:2→1:3 (11 s), Al-Baqarah 2:2→2:3 (17 s)
    dan 2:4→2:5 (15 s), An-Naba 78:4→78:5 (17 s, lalu lompat dan Salah palsu);
  - rekaman An-Naba pemilik (build debug, `.cache/n9-1208/sessions/20261208-120959.f32`): model tidak menulis huruf
    selama 14,5 s;
  - aliran model yang dimulai 1 s sebelum ayat 5 menulisnya utuh.
- **Perbaikan:** penjaga di `Murojaah`. Bila blank menang tetapi huruf ≥ −5 ada di bawahnya selama 6 frame, memori
  encoder dikosongkan dan audio sejak suara itu didengar ulang.
- **Hasil:**
  - rekaman pemilik (`ReplayTest`): 2 Salah palsu + 1 lompat → 0;
  - Qahtani/Husary An-Naba 1–8 dan Husary Al-Baqarah 1–6: tidak berubah;
  - di HP (rekaman pemilik sebagai input mic): 48 kata benar, tanpa lompat; jeda p95 0,82 s, maksimum 1,7 s saat
    dengar ulang.
- **Kata pertama:** "عَمَّ" pada bacaan pemilik kini Benar. Dua langkah pertama memakai 1120 ms.
- **Uji lain di Note 9:**
  - penjaga layar: di layar murojaah WindowManager memegang `SCREEN_BRIGHT_WAKE_LOCK` untuk aplikasi, dan di Beranda
    tidak;
  - unduhan Juz 9 (APK rilis): sheet ditutup dan dibuka lagi → status "Mengunduh" tetap, tanpa tombol Unduh kedua;
  - Wi-Fi dimatikan 8 s → status tetap "Mengunduh", lalu lanjut sendiri setelah Wi-Fi menyala. Kecepatan GitHub saat
    uji hanya ±35–60 KB/s.
- **Alat baru:** `tools/make_replay.py` dan `ReplayTest` untuk memutar ulang rekaman debug sesi di PC.
- **Belum diuji:**
  - layar tetap menyala tanpa USB di HP dengan batas waktu 30 s;
  - bacaan pemilik yang baru, tanpa pengulangan akibat macet (rekaman uji masih memuat pengulangan itu).

## Rilis 0.1.0 (2026-12-08)

- **Release:**
  - `juz-v1`: `juz01.zip` … `juz10.zip` + `manifest.json`; `base` di `packs.json` menunjuk ke sini;
  - `v0.1.0`: `lisan-0.1.0.apk`, rilis bertanda tangan (CN=Lisan, keystore di luar repo), versionCode 1.
- **Uji APK rilis di Note 9** (dipasang berdampingan dengan build debug):
  - Juz 1–10 menampilkan ukuran unduhan;
  - Unduh Juz 10: Wi-Fi dimatikan di ±25% → "Gagal", lalu Wi-Fi dinyalakan dan Unduh diketuk lagi → unduhan
    lanjut dari 23%, tidak mulai dari nol;
  - selesai → aplikasi memuat ulang, Juz 10 "terpasang", halaman 182 tampil dengan font halaman QCF, mulai dari Al-Anfal
    41. Paket tetap ada setelah APK diperbarui.
- **Diperbaiki dari uji ini:**
  - pesan gagal unduh dulu menampilkan teks sistem mentah ("Read error: ssl=0x…"). Sekarang: "koneksi terputus atau
    penyimpanan penuh". Alasan buatan sendiri, seperti checksum, tetap tampil;
  - jadwal Beranda menulis "ayat 1–75" untuk Al-Anfal, padahal yang terpasang mulai ayat 41. Sekarang rentangnya ayat
    yang benar-benar dimuat.
- **Belum diuji:**
  - suara koreksi dari paket juz 10 saat membaca sungguhan;
  - pemblokiran host lain lewat proxy;
  - mode pesawat dengan juz unduhan.

## Ikon aplikasi dan splash (2026-12-08)

- **Ikon:**
  - adaptive icon `mipmap-anydpi-v26/ic_launcher(_round).xml`: foreground, latar navy `#031833`, monochrome;
  - ketiga lapisannya dibuat dari `design/assets/ikon/*.svg` lewat `tools/svg_to_vector.py` (108 dp, `<g>`/`<circle>`/
    `<rect>` jadi path, `fill-rule="evenodd"` dipertahankan sebagai `android:fillType="evenOdd"`).
- **Splash:**
  - atribut Android 12 (`windowSplashScreenBackground` `#031833`, `windowSplashScreenAnimatedIcon` =
    `ic_launcher_foreground`);
  - `androidx.core:core-splashscreen` menampilkan hal yang sama di Android lama (Note 9 = Android 10). Splash tampil
    sampai bingkai pertama, lalu langsung ke Beranda.
- **Gambar latar Zhuhur dan Ashar** versi baru (JPEG q90: 159→86 KB dan 166→85 KB, PSNR 46,7 / 44,5 dB). Bulan sabit di
  Zhuhur sudah tidak ada, dan menara Ashar tidak lagi menabrak pill. Catatannya dihapus dari DESIGN_GAPS.
- **Note 9** (`docs/screenshots/`):
  - `splash.png`;
  - `ikon-info-aplikasi.png` (mask squircle Samsung);
  - `ikon-aplikasi-terkini.png`;
  - `beranda-1-zhuhur.png`, `beranda-2-ashar.png` (gambar baru).

  Launcher di Note 9 (Minimalist Launcher) hanya menampilkan nama aplikasi tanpa ikon, jadi ikon difoto dari Info
  aplikasi dan layar aplikasi terkini.

## Putaran 2026-12-08: Beranda dengan latar 6 waktu (ADR 0020)

- **Latar:**
  - 6 gambar ilustrasi (Subuh, Zhuhur/Dhuha, Ashar, Maghrib, Isya, Sepertiga malam) di `res/drawable-nodpi`,
    `ContentScale.Crop`, dengan warna fallback periode di bawahnya;
  - warna teks, pill waktu, pill tanggal, streak (ikon api), dan ikon status bar mengikuti token `beranda.*`;
  - judul Isya diberi bayangan; pudar silang 300 ms saat periode berganti (dicek tiap menit);
  - aset vektor langit/masjid lama dihapus.
- **Waktu salat dihitung di HP:**
  - adhan2 0.0.5 (MIT), metode Kemenag RI (Subuh 20°, Isya 18°, Ashar Syafi'i, ihtiyath 2 menit);
  - kota dipilih manual dari 46 kota (WIB/WITA/WIT), default Jakarta, tanpa izin lokasi dan internet;
  - sepertiga malam = Maghrib + 2/3 × (Subuh esok − Maghrib);
  - Jakarta 8 Des 2026: 04:07 / 05:28 / 11:46 / 15:13 / 18:01 / 19:17 (uji: dalam 10 menit dari tabel Kemenag).
- **Sapaan:**
  - nama opsional di onboarding (langkah "Menyiapkan penyimak", bersama pilihan kota) dan di Pengaturan;
  - kosong → "Assalamu'alaikum".
- **Ukuran:**
  - JPEG disimpan ulang kualitas 90: 1112 → 498 KB (PSNR ≥ 44,9 dB, SSIM ≥ 0,985, tanpa beda terlihat pada potongan
    2×);
  - isi APK +1,09 MB: gambar +0,51 MB, kode adhan2 + kotlinx-datetime +0,58 MB (debug, belum diperkecil). Berkas APK
    277,26 → 277,61 MB.
- **Note 9:** `docs/screenshots/`:
  - `beranda-sekarang.png` (08:27, "Waktu Dhuha");
  - `beranda-0-subuh` … `beranda-5-sepertiga-malam` (varian dipaksa dengan `--ei waktu N`, debug saja);
  - `beranda-nama-makassar.png` (sapaan dengan nama);
  - `pengaturan-kota.png`.

  Di HP, nama dikosongkan lagi dan kota dikembalikan ke Jakarta.
- **Butir 7 terbukti di HP:** kesalahan kemarin muncul pagi ini di jadwal ("Ulang kesalahan · Al-Baqarah / An-Naba").
- **Celah desain** (DESIGN_GAPS): ujung menara Ashar menabrak pill "Waktu Ashar" (terlihat di screenshot), dan ada
  bulan sabit di varian Zhuhur. Asal/lisensi gambar latar perlu diisi di RILIS-CHECKLIST.

## Putaran 2026-12-07 malam: penahanan tanda sesudah jeda napas, daftar rilis

Keputusan pemilik:
- Paket juz 2–10 tidak dipasang sekarang. Jalurnya tetap GitHub Release; tombol "Belum tersedia" sampai `base` diisi.
- Tidak ada remote dan tidak ada push.

**Penahanan tanda sesudah jeda napas (ADR 0019).** Tanda yang ditahan sesudah jeda napas kini lepas paling lambat 20
frame sesudah bacaan berlanjut, begitu satu kata baru terbaca benar (sebelumnya 40 frame atau 2 kata). Aturan lama
tetap berlaku selama pembaca masih mengulang, atau bila penahanan dimulai hanya oleh blank model.

| Rekaman berisi 18 kesalahan, Lancar, Langsung | Sebelum | Sesudah |
| --- | --- | --- |
| Tanda sesudah jeda napas, dari bacaan berlanjut, maks (Note 9) | 4,25 s | **2,60 s** (6 tanda: 1,4–2,6 s) |
| … offline (`FeedTest`), p50 / maks | 1,85 / 4,17 s | 1,85 / 2,49 s |
| Suara palsu: Note 9 / harness 560 / harness 160 | 0% / 0,98% / 0,75% | **0%** / 0,98% / 0,75% |
| Salah palsu: Note 9 / offline | 1,9% / 3 kata | 2,6% (+1: 78:38#8 إِلَّا sesudah waqaf ۖ) / 3 kata |
| Awal kesalahan → suara, p50 (Note 9) | 2,97 s | 3,01 s |

Total p50 hampir tidak berubah karena sisa jedanya adalah jeda napas pembaca sendiri (3,4–3,8 s di rekaman), tepat
sesudah kata yang salah. Kesalahan itu baru pasti saat bacaan berlanjut. Ukuran baru: rekaman feed bisa diputar
ulang offline (`tools/make_feed_case.py`, `FeedTest`), sama seperti di HP tetapi deterministik.

**Daftar rilis:** `docs/RILIS-CHECKLIST.md` memuat:
- lisensi dan izin (model CC BY-NC, data dan audio QF, font QCF, Tanzil, Apache/MIT/OFL);
- pilihan bila izin audio tidak didapat;
- isi README, catatan privasi;
- langkah repo, Release, dan `base`;
- build rilis dan uji akhir.

## Putaran 2026-12-07: akhir ayat, buka optimis, logat (butir 1–3)

Keputusan pemilik: langkah minimal **560 ms** di semua HP. Warm-up hanya mengukur 560/1120 ms; label Pengaturan
"560–1120 ms".

Pilihan "Kecepatan koreksi suara: Cepat" sudah dihapus (keputusan pemilik): yang berlaku hanya Hati-hati.

**Note 9 (2026-12-07 siang).** HP dipanaskan dengan benchmark (37,5 °C, status termal 0), langkah 560 ms, koreksi
Langsung, Hafalan. Rekamannya Qahtani An-Naba 1–40.

| | Bersih, Lancar | Berisi kesalahan, Lancar | Berisi kesalahan, Ketat | Note 9 putaran lalu |
| --- | --- | --- | --- | --- |
| Kata selesai → tampil, p50 / p95 | **27 / 548 ms** | 119 / 861 ms | 97 / 908 ms | 461 / 735 · 489 / 1413 ms |
| Kata benar dibuka lebih dulu / ditarik kembali | 137 dari 173 / 0 | 106 dari 155 / 0 | 106 / 0 | – |
| Kata salah yang sempat dibuka | – | 3, semua ditarik | 3, semua ditarik | – |
| Salah palsu | 1/173 (عَمَّ) | 3/155 = 1,9% | 3/155 = 1,9% | 0 · 1,3% |
| Suara palsu | 0 | 0% | 0% | 0% |
| Ragu di kata benar | 0 | 5 | 9 (Ragu Ketat −4) | – |
| Catatan makhraj | – | – | 0 | – |
| Recall tanda / suara | – | 16/18, 11/18 | 16/18, 11/18 | 15/18, 11/18 |
| Penanda tertinggal > 1 s | 0% | 8% | 8% | 0 · 7% |
| Lag pipeline p50 / p95 | 260 / 310 ms | 298 / 420 ms | 299 / 444 ms | 257 / 392 · 288 / 428 |

**Awal kesalahan → suara di HP:** p50 2,97 s, p95 7,1 s (n=11). Harness: 1,59 s. Rinciannya:

| Kesalahan | n | p50 |
| --- | --- | --- |
| Tidak tepat sesudah jeda napas | 5 | **1,78 s**: harness 1,59 s ditambah pipa HP panas (0,66 vs 0,45 s) |
| Tepat sesudah jeda napas (kata ke-2 ayat, dsb.) | 6 | **6,3–9,4 s** |

Kelompok kedua tertahan oleh aturan §5.5: tanda sesudah jeda napas ditahan sampai bacaan kembali di jalur (2 kata
benar, atau 3,2 s bicara), supaya waqaf lalu ibtida' tidak memicu koreksi. Inilah bagian "menunggu bukti" yang dominan
di HP. Ambang suara tetap 0.

**5. Catatan tajwid per ayat (ADR 0015).** tajweed-v2 (Apache-2.0, 23 MB) berjalan di latar sesudah tiap ayat
diputuskan. Hasilnya muncul di Ringkasan sebagai "Catatan tajwid (otomatis, bisa keliru)", tanpa suara dan tanpa tanda
merah. Yang dicek: mad wajib/lazim, ghunnah, ikhfa/iqlab, qalqalah, dan ta marbutah saat waqaf.

| Rekaman benar (Qahtani + Husary An-Naba) | PC | Note 9 (Qahtani, sesi sungguhan) |
| --- | --- | --- |
| Catatan palsu | 2 dari 86 aturan, 80 ayat | **0**, 22 ayat (sebelum jendela audio dibetulkan: 4) |
| Waktu per ayat, p50 / p95 / maks | 154 ms | **605 / 1184 / 2510 ms** (±10% panjang ayat) |
| Ayat dilewati karena HP panas | – | 5 dari 27 |
| Dampak ke penyimak | – | penanda tertinggal > 1 s tetap 0; lag p95 411 ms (sebelumnya 310) |

Recall pada kesalahan tajwid sungguhan belum diukur, karena belum ada rekaman pembaca yang keliru tajwidnya.

**4. Waqaf.** Sumber data (api.quran.com `text_uthmani`) memuat semua tanda waqaf. Juz 1 berisi ۖ 70, ۗ 30, ۚ 48, ۛ 2,
ۙ 2 (mis. 2:25), dan ۘ 2 (mis. 2:26). Juz 30 memang hanya berisi ۖ (8), ۚ (10), dan ۜ saktah (1), tanpa لا dan مـ.
Butir 4 dikerjakan memakai data juz 1–10 dari butir 6.

**5 (lanjutan).** Ayat panjang (> 28 s, banyak di juz 1–10) kini didengar per potongan di jeda napas, karena model
maksimal 30 s. Sebelumnya separuh akhir 2:25 menghasilkan banyak catatan palsu. Idgham bighunnah tidak dicek lagi:
8 dari 9 catatan palsu Husary 2:1–30 berasal dari situ. Sesudahnya: Husary 2:1–30 1 catatan palsu dari 108 aturan
(13 ayat > 28 s), An-Naba Qahtani + Husary 0 dari 68.

**4. Catatan waqaf & ibtida' (ADR 0017).** Ringkasan menampilkan catatan, tanpa suara, untuk:
- berhenti di tanda لا;
- tidak berhenti di waqaf lazim (مـ);
- berhenti di paruh pertama kata;
- berhenti di tengah ayat tanpa tanda lalu langsung melanjutkan dari kata berikutnya.

"Memutus idhafah" tidak dicek, karena butuh data i'rab. Hasil: harness 2 sesi satu surat 0 catatan palsu; Note 9
Husary 2:25–26 (ۙ dan ۘ, dari paket juz 1) 0 catatan.

**6. Paket juz (ADR 0016).**
- Izin INTERNET hanya untuk mengunduh paket juz yang dipilih pengguna dari GitHub Releases. `network_security_config`
  tidak memercayai host lain, ACCESS_NETWORK_STATE tetap dibuang, dan suara/rekaman/log tidak pernah dikirim.
- Daftar paket (ukuran, SHA-256) ikut di APK, sehingga tidak ada jaringan sebelum "Unduh" diketuk. Unduhan dilanjutkan
  bila terputus, lalu diperiksa (uji: paket benar terpasang, checksum salah ditolak, entri di luar folder ditolak).
- Teks onboarding/privasi: "Internet hanya dipakai untuk mengunduh paket juz. Suara Anda tidak pernah dikirim."
- Mushaf, font halaman, audio koreksi, dan rujukan tajwid kini multi-juz. Riwayat sesi menyimpan id kata QF, dengan
  konversi sekali untuk data lama, supaya tidak bergeser saat paket ditambah.
- Note 9, juz 1 dipasang dari paket: tab Juz "Juz 1 · Hal. 1–21 · terpasang", halaman 2 tampil dengan font paket,
  sesi Husary 2:1–5: 36 kata terkonfirmasi, 0 Salah.
- Mutasyabihat juz 1–10 (otomatis, perlu ditinjau guru): 176 pasangan (121 awal sama, 55 mirip), ikut di paket dan
  dipakai spanduk lompat ayat.
- Ukuran paket (`.cache/packs/juzNN.zip`, SHA-256 di `files/packs.json`):

  | Juz | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 | Total |
  | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
  | MB | 23,6 | 21,4 | 24,1 | 21,8 | 20,8 | 20,9 | 24,1 | 21,6 | 20,9 | 19,5 | 218,7 |
  | Kata | 2522 | 2578 | 2622 | 2506 | 2579 | 2503 | 2774 | 2566 | 2486 | 2389 | 25 525 |

  Sekitar 85% isinya audio koreksi per kata. Juz 30 di APK: ±25 MB.
- **Belum:** rilis GitHub (repo belum punya remote). Untuk menerbitkan: unggah `.cache/packs/juz01.zip`…`juz10.zip`
  ke sebuah Release, lalu isi `base` di `files/packs.json` dengan alamat unduhnya
  (`https://github.com/<pemilik>/<repo>/releases/download/<tag>/`). Selama kosong, tombol tertulis "Belum tersedia".

**7. Prioritas rendah (ADR 0018).**
- Kesalahan masuk daftar ulang dan muncul di jadwal Beranda mulai besok. Kata keluar sesudah 3 hari benar
  berturut-turut (tabel `review`, migrasi skema v2, terbukti jalan di Note 9).
- Kuis di Pilih bacaan: "ayat berikutnya" atau "lanjutkan ayat".

Sebelum HP tersedia, angka di bawah ini dari harness offline, langkah 560 ms, output model asli (Qahtani/Husary).

**1. Lupa awal ayat berikutnya (ADR 0012).** Petunjuk akhir ayat kini juga muncul saat pembaca mengulang kata-kata
akhir ayat ≥ 2 kali, atau bicara/bergumam ≥ 3 s tanpa satu kata pun terbaca bersih. Sebelumnya petunjuk hanya muncul
setelah 4 s sunyi, dan diblokir selama ulangan. Urutan levelnya: huruf awal, lalu +2 s suara qari 2–3 kata awal, lalu
+3 s tampilkan ayat. Level naik hanya selama masih tersendat. Dari dalam ulangan, kata pertama ayat berikutnya langsung
bisa menyusul, sehingga penanda pindah begitu hurufnya terdengar.
- Uji baru (`SessionTest`):
  - ulang akhir ayat 2× (yang kedua terpotong), lalu lanjut: petunjuk 1 saat mengulang, kata pertama ayat berikutnya
    terkonfirmasi ≤ 640 ms sesudah mulai diucapkan, tanpa tanda;
  - ulang 3× tanpa lanjut, lalu bergumam: petunjuk 1, 2, 3 tanpa menunggu sunyi;
  - hanya bergumam: petunjuk 1 sesudah ±3 s.
- Harness: 0 petunjuk di 2 sesi satu surat penuh. Bunyi 0/40 di ulangan alami dan 0/40 di kontrol jeda. Salah palsu,
  recall, dan lompat tidak berubah.
- Bunyi di ulangan sintetis naik 7 → 12 dari 60. Ini artefak: untuk kata yang diulang dari klip yang sama, model hanya
  menulis blank.
- Harness kini mengambil "bicara" sesi satu surat dari level audio lewat `NoiseFloor` aplikasi. Sebelumnya seluruh klip
  dianggap bicara, sehingga aturan sunyi tidak pernah teruji di sana.

**2. Buka optimis dan kecepatan suara (ADR 0013).**

| Harness 560 ms, Lancar | Sebelum | Sesudah |
| --- | --- | --- |
| Kata selesai → tampil, p50 / p95 | 235 / 1050 ms | **−55 / 822 ms** (sering tampil sebelum kata selesai) |
| Kata benar dibuka lalu ditarik kembali | – | **0,7%** dari 2254 (Ketat 0,7%) |
| Kata salah yang sempat dibuka | – | 12, semua ditarik kembali |
| Salah palsu | 2,0% | 2,0% |

| Kecepatan koreksi suara (Lancar, harness; "Cepat" lalu dihapus) | Hati-hati | Cepat |
| --- | --- | --- |
| Suara palsu per kata benar | 0,98% | 2,24% |
| Recall suara terlewat / tertukar | 55/60, 43/60 | 59/60, 57/60 |
| Awal kesalahan → bunyi, p50 / p95 | 1,59 / 4,33 s | 1,65 / 4,56 s |

Rincian jeda kesalahan → suara, p50 (Hati-hati, harness):

| Bagian | Waktu |
| --- | --- |
| Model menulis huruf pertama dari yang diucapkan | 614 ms |
| Penyelaras memutuskan | 560 ms |
| Ambang suara | 0 ms |
| Potongan 560 ms + inferensi | 449 ms |

Ambang tidak menambah jeda, karena suara yang berbunyi keluar bersamaan dengan tanda merah. Cepat hanya menambah jumlah
kesalahan yang berbunyi, dan melewati target suara palsu ≤ 1%. Di Note 9 yang panas, pipa (antrean + inferensi)
menambah jeda: p50 2,5 s di putaran sebelumnya.

**3. Logat (ADR 0014).**
- Lancar = toleran logat Indonesia/Asia Tenggara.
- Ketat = makhraj kurang sempurna menjadi Ragu tanpa suara, dengan catatan "perhatikan makhraj ق" di chip halaman dan di
  ringkasan. Salah dan suara hanya bila huruf berubah ke luar pasangannya.
- Pasangan huruf dan ambang ada di `files/logat.json` (`"status": "perlu ditinjau ustadz"`). Arti kedua mode tertulis
  di Pengaturan.

| Harness 560 ms, Ketat | Sebelum | Sesudah |
| --- | --- | --- |
| Salah palsu | 3,2% | **2,0%** (sama dengan Lancar) |
| Ragu palsu | 2,3% | 2,2% |
| Catatan makhraj di kata benar (qari Arab: semuanya salah dengar model) | – | 0,6% |
| Recall tanda terlewat / tertukar | 58/60, 58/60 | 58/60, 57/60 |

## Galaxy A52 vs Note 9 (2026-12-06 malam)

Galaxy A52 (SM-A525F, Android 14, Snapdragon 720G), APK debug yang sama, Lancar, koreksi Langsung. Battery Saver
dimatikan selama uji lalu dikembalikan. HP dipanaskan ±7 menit dengan benchmark. A52 jauh lebih dingin daripada Note 9
dan satu langkah 160 ms hanya ±60 ms, sehingga Pacer memakai langkah **160 ms** hampir sepanjang sesi. Note 9 yang
panas memakai 560 ms.

| Rekaman Qahtani An-Naba 1–40 | Note 9, langkah 560 | A52, langkah 160 (otomatis) | A52, langkah 560 (dipaku) |
| --- | --- | --- | --- |
| Suhu baterai akhir (status termal) | 40–42 °C | 34,0 °C bersih, 35,6 °C kesalahan (2) | 35,2 °C (1) |
| Bersih: kata selesai → terbuka, p50 / p95 | 461 / 735 ms | **183 / 571 ms** | – |
| Bersih: Salah / Ragu / suara | 0 / 0 / 0 | 0 / 1 / 0 | – |
| Kesalahan: kata selesai → terbuka, p50 / p95 | 489 / 1413 ms | 255 / 3168 ms | 423 / 1005 ms |
| Kesalahan: awal kesalahan → suara, p50 / p95 | 2,5 / 6,7 s (n=11) | 6,4 / 7,6 s (n=12) | 3,0 / 7,0 s (n=11) |
| Salah palsu per kata benar | 2/155 = 1,3% | 6/155 = **3,9%** ❌ | 3/155 = 1,9% |
| Suara palsu | 0% | 0% | 0% |
| Recall tanda / suara | 15/18, 11/18 | 16/18, 12/18 | 16/18, 11/18 |
| Langkah dengan penanda tertinggal > 1 s | 7% | 13% | 8% |
| Lag pipeline p50 / p95 / maks | 288 / 428 / 638 ms | 103 / 158 / 278 ms | 177 / 223 / 356 ms |

**Temuan:**
- Dengan langkah 160 ms, kata benar terbuka paling cepat. Di sekitar kesalahan, penyelaras lebih lama memutuskan dan
  Salah palsu melewati 3%.
- Feed yang sama di A52 dengan langkah dipaku 560 ms kembali setara Note 9. Jadi penyebabnya ukuran langkah, bukan HP.
- Sampel satu sesi per setelan. Selisih Salah palsu (6 vs 3 kata) masih bisa variasi, tetapi penanda tertinggal dan
  p95 kata terbuka konsisten.

**Diputuskan (2026-12-07):** langkah minimum 560 ms untuk semua HP. Untuk uji, langkah bisa dipaku dengan `--ei step 560` (debug saja) di
samping `--es feed`.

## Putaran terbaru: barge-in, lompat ayat, pembuka, latensi (2026-12-06 sore)

Semua angka HP diukur di Note 9 yang dipanaskan (40–42 °C, perlambatan ×2,9–3,3, sehingga sebagian besar langkah
560 ms), dengan Mode Lancar dan koreksi suara **Langsung**. Sumbernya rekaman Qahtani An-Naba 1–40 yang diputar real
time lewat jalur aplikasi.

**1. Membaca saat koreksi berbunyi (ADR 0011).** Audio selama pemutaran kini diteruskan ke penyelaras, dengan token
yang mengeja kata yang sedang diputar qari dimasking. Koreksi berhenti seketika saat huruf lain terdengar (fade 30 ms).
Kata yang tumpang tindih dengan jendela pemutaran tidak pernah ditandai.

| Rekaman berisi 18 kesalahan sengaja (8 terlewat, 10 tertukar), koreksi Langsung | Sebelum | Sesudah | Target |
| --- | --- | --- | --- |
| Salah palsu per kata benar | 20/155 = 12,9% | **2/155 = 1,3%** | ≤ 3% ✅ |
| Suara koreksi palsu per kata benar | 7/155 = 4,5% | **0/155 = 0%** | ≤ 1% ✅ |
| Recall tanda (terlewat + tertukar) | 17/18 | 15/18 = 83% | ≥ 85% ⚠️ (kurang 1 kata; sampel kecil) |
| Recall suara | 13/18 | 11/18 | |
| Lompatan posisi palsu | – | 0 | |

Pada rekaman bersih dengan koreksi Langsung: 173/173 kata terkonfirmasi, 0 Salah, 0 Ragu, 0 suara, dan penanda tidak
pernah tertinggal > 1 s.

**2. Lompat ayat.** Pencari posisi (`AyahSpotter`) kini memakai pembanding huruf imla'i yang sama.

| Harness, langkah 160 ms, Lancar | Sebelum | Sesudah | Target |
| --- | --- | --- | --- |
| Lompat ayat terdeteksi | 76% | **93%** (560 ms: 97%) | ≥ 85% ✅ |
| Posisi baru ketemu (audio), p50 / p95 | 2,9 / 5,5 s | **2,1 / 4,4 s** (560 ms: 1,8 / 4,6 s) | ≤ 1,5 s ❌ |
| Lompatan palsu (2 sesi panjang) | 0 | 0 | |
| Salah palsu semua kata / sesi panjang | 1,3% / 0,3% | 1,4% / 0,0% | tidak naik ✅ |

Target 1,5 s tidak tercapai. Tanpa syarat "ada huruf asing" bisa 1,7 s, tetapi muncul 4–17 lompatan palsu. Batasnya
kecepatan model mengeluarkan huruf ayat baru (±0,5 s sesudah kata dimulai), ditambah kata pertama ayat baru yang
harus selesai dulu. Syarat kata pertama itu ditambahkan setelah uji di HP: satu kata pengganti yang kebetulan berasal
dari ayat lain sempat dianggap lompat ke ayat itu.

**3. Isti'adzah/basmalah.**
- Keduanya kini kata pembuka opsional di awal sesi dan tidak pernah dinilai; untuk rentang yang dimulai di 1:1, hanya
  isti'adzah.
- Diuji dengan isti'adzah + basmalah Husary dan basmalah Qahtani (EveryAyah) sebelum An-Naba dan Al-'Adiyat: Lancar 0
  Salah palsu (langkah 160 ms).
- **Temuan:** kasus عَمَّ di awal bukan karena basmalah, karena klip Qahtani 78:1 tidak berisi basmalah. Model
  mendengar ع Qahtani sebagai أ. Penyebab ini diatasi dengan kelas huruf dekat makhraj di Lancar (ع/ا, ح/ه, س/ص/ث, د/ض,
  ذ/ز/ظ, ت/ط, ك/ق). Di Ketat, huruf-huruf ini tetap dibedakan.

**4. Latensi di Note 9 (HP panas, sebagian besar langkah 560 ms):**

| | p50 | p95 |
| --- | --- | --- |
| Kata selesai diucapkan → kata terbuka di layar (rekaman bersih) | **461 ms** | **735 ms** |
| — rekaman berisi kesalahan | 489 ms | 1413 ms |
| Awal kesalahan → suara koreksi terdengar (11 dari 18 kesalahan berbunyi) | **2,5 s** | **6,7 s** |

Di harness (langkah 160 ms, HP dingin): kata terbuka p50 32 ms, Salah p50 1,6 s. Suara koreksi kini jauh lebih
selektif daripada tanda merah, sehingga suara keluar lebih lambat dari tanda: ia menunggu bukti kuat (kata tidak cocok
sama sekali, kata terlewat, atau ≥ 2 huruf asing).

Di HP uji: koreksi suara sudah **Langsung** dan mode **Lancar**.

## Putaran sebelumnya: Salah palsu ±10% → ≤ 3%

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

- **Lompat ayat:** posisi baru p50 ±2 s, belum ≤ 1,5 s (ADR 0011).
- **Suara koreksi** p50 2,5 s setelah awal kesalahan; 61% kesalahan sengaja di HP berbunyi (tanda merah 83%).
- **Basmalah di antara dua surat** dalam satu rentang belum diperlakukan sebagai pembuka.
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

**Putaran terbaru (barge-in, lompat, pembuka)**
- [ ] **Barge-in.** Saat koreksi berbunyi, terus membaca kata berikutnya. Koreksi harus berhenti seketika, dan kata yang
      Anda baca saat itu tidak boleh ditandai merah.
- [ ] **Diam mendengarkan koreksi**, lalu ulangi kata itu: tidak ada tanda tambahan, kata tercatat "diulang setelah
      disimak".
- [ ] **Isti'adzah + basmalah** sebelum ayat pertama: tidak ada tanda, kata pertama tidak merah.
- [ ] **Lompat** dari ayat 3 ke ayat 20: penanda pindah ±2 detik setelah Anda mulai ayat 20.
- [ ] **Mengganti satu kata dengan kata dari ayat lain** (terutama kata pertama ayat itu): kata itu merah, penanda
      tidak pindah ke ayat lain.

**Putaran sebelumnya (Salah palsu)**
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

**D. Putaran 2026-12-07**

16. [ ] Lupa ayat berikutnya sambil **mengulang 1–3 kata terakhir 2–3 kali**: huruf awal muncul tanpa menunggu diam,
        lalu suara qari 2–3 kata awal, lalu ayatnya. Begitu kata pertama ayat berikutnya diucapkan, penanda langsung
        pindah ke sana.
17. [ ] Lupa sambil **bergumam** ±3 s di akhir ayat: huruf awal muncul. Membaca ulang satu ayat dengan lancar (sekali)
        tidak memicu petunjuk.
18. [ ] Buka optimis: kata terbuka sebelum selesai diucapkan. Catat kata yang terbuka lalu berubah jadi Ragu/Salah.
19. [ ] Pengaturan → Kecepatan koreksi suara "Cepat": setiap tanda merah berbunyi. Bandingkan dengan "Hati-hati".
20. [ ] Ketat: ucapkan ق sebagai ك (atau ع sebagai أ) dengan sengaja. Kata menjadi Ragu tanpa suara, dengan chip
        "Perhatikan makhraj ق", dan tercatat di Ringkasan → "Catatan makhraj". Lancar menerimanya tanpa tanda.

21. [ ] Ringkasan → "Catatan tajwid (otomatis, bisa keliru)": baca satu ayat dengan ghunnah/ikhfa/qalqalah yang
        sengaja dihilangkan. Catatan muncul untuk kata itu. Bacaan yang benar sebaiknya tanpa catatan.
22. [ ] Waqaf (juz 1, setelah paket terpasang): berhenti di لا pada 2:25 ("رِزْقًا ۙ"), atau terus tanpa berhenti di
        مـ pada 2:26 ("مَثَلًا ۘ"). Ringkasan → "Catatan waqaf & ibtida'".
23. [ ] Berhenti di tengah ayat tanpa tanda lalu langsung lanjut dari kata berikutnya: ada catatan ibtida'. Mengulang
        beberapa kata dulu: tidak ada catatan.
24. [ ] Pilih bacaan → Kuis: ayat yang ditampilkan di atas halaman, lalu baca ayat sesudahnya (atau lanjutkan ayat).
25. [ ] Buat beberapa kesalahan hari ini. Besok kata itu muncul di jadwal "Ulang kesalahan".

**Dari daftar sebelumnya (masih berlaku)**

11. [ ] Kata terlewat dan kata tertukar ditandai, dan suara qari diputar dengan koreksi Langsung.
12. [ ] Loopback: diam saat koreksi berbunyi. Kata berikutnya tidak boleh terbuka.
13. [ ] Barge-in: lanjut membaca saat koreksi berbunyi. Suara berhenti halus.
14. [ ] Ringkasan: "Bacaanmu" dan "Yang benar" berbunyi.
15. [ ] Bandingkan Ketat vs Lancar pada bacaan yang benar: hitung tanda merah per halaman.
