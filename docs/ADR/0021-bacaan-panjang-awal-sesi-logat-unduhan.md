# ADR 0021 · Bacaan panjang, kata pertama, logat, dan unduhan juz

- Status: diterima (2026-12-08)
- Laporan pemilik (Note 9, APK 0.1.0):
  1. unduhan juz sering gagal;
  2. sesudah ±3 ayat koreksi berhenti, lalu menyambung lagi dengan jeda;
  3. kata pertama ayat pertama selalu Salah;
  4. minta korektor disesuaikan dengan logat Indonesia/Asia Tenggara;
  5. minta perekaman bisa lama dan tetap real time.

## Keputusan

1. **Layar tetap menyala selama layar murojaah terbuka** (`FLAG_KEEP_SCREEN_ON` lewat `AppDeps.keepScreenOn`).
   - Pembaca tidak menyentuh HP saat membaca. Setelah batas waktu layar (Note 9: 30 detik, ±3 ayat), layar mati dan
     aplikasi masuk latar belakang. Sejak Android 9, aplikasi di latar belakang hanya menerima sunyi dari mikrofon.
   - Akibatnya penyimak berhenti sampai layar disentuh lagi.
   - Selama uji, gejala ini tersembunyi karena HP terpasang USB dengan `svc power stayon usb`.
2. **Frame sunyi digital tidak masuk statistik normalisasi** (`Frontend`, juga `tools/stream_ref.py`).
   - Mikrofon Note 9/A52 mengirim nol murni selama ±1,1–1,5 detik pertama.
   - Statistik awal normalisasi hanya bernilai 50 frame (0,5 s), sedangkan sunyi awal itu ±150 frame bernilai log(guard).
     Rata-ratanya terseret turun, sehingga suara pertama dinormalisasi terlalu keras.
   - Frame dengan energi di bawah `LOG_GUARD` di semua kanal tetap dinormalisasi, tetapi tidak memperbarui statistik.
3. **Awal sesi memakai langkah terbesar (1120 ms)** sampai ±2 detik suara terdengar, lalu kembali ke langkah biasa
   (`Pacer.opening`).
   - Look-ahead terpanjang model lebih sering mendengar kata pertama utuh.
   - Biayanya ±0,5 detik jeda tambahan, hanya di awal sesi.
4. **Kata pertama sesi yang hanya kehilangan huruf menjadi Ragu, bukan Salah.**
   - Syaratnya: semua huruf yang terdengar sejak kata itu dimulai, berurutan, ada di kata itu dan kata berikutnya
     (pasangan makhraj dianggap sama).
   - Huruf asing tetap Salah, begitu pula kata yang terlewat. Kehilangan huruf yang sama di tengah sesi tetap Salah.
5. **Logat:** `logat.json` ditambah 4 pasangan.
   - Pasangan baru: خ→ه, غ→ك, ش→س, ف→ب (p/f logat Sunda).
   - Teks Lancar di Pengaturan sekarang dibuat dari daftar ini. Statusnya tetap "perlu ditinjau ustadz".
6. **Catatan tajwid per ayat:** 1 thread ORT, prioritas `THREAD_PRIORITY_BACKGROUND`. Android lalu menaruhnya di
   kelompok CPU latar, sehingga penyimak (4 thread di core besar) tidak direbut. Pemuatan modelnya juga berprioritas
   latar.
7. **Unduhan juz** (`Downloads` di kode bersama):
   - Status unduhan disimpan di objek tingkat proses, bukan di baris daftar. Dulu status hilang saat baris tergulir,
     sheet ditutup, atau aplikasi dimuat ulang. Mengetuk Unduh lagi menulis `.part` yang sama dua kali, dan hasilnya
     gagal ukuran/checksum.
   - Satu juz hanya bisa diunduh sekali dalam satu waktu.
   - Koneksi putus atau server sibuk (5xx/429): unduhan dilanjutkan otomatis dari `.part`. Batasnya 5 kali berturut-turut
     tanpa byte baru, dengan jeda 2/4/6/8 detik.
   - Aplikasi dimuat ulang setelah semua unduhan selesai, dan hanya di Beranda (tidak di tengah murojaah).
8. **Build debug menyimpan audio sesi** (`<tanggal>.f32` di samping log JSONL, 16 kHz float32, format `--es feed`).
   Tujuannya agar bacaan yang bermasalah bisa diputar ulang dan diperiksa. Build rilis tidak menulis apa pun.
9. **Memori sesi panjang:** potongan rekaman dilepas saat disalin ke ringkasan, sehingga rekaman 1 juz (±2 MB per menit)
   tidak tersimpan dua kali di memori.

## Ukuran

- **Kata pertama ayat tidak terdengar utuh** (276 awal ayat juz 30, Husary + Qahtani, 1,2 s sunyi digital di depan; huruf
  panjang diabaikan, pasangan makhraj dianggap sama):

  | Varian | Hasil |
  | --- | --- |
  | Frontend lama, langkah 560 | 16,3% |
  | Frontend baru, 560 | 9,4% |
  | Frontend baru, semua 1120 | 6,9% |
  | Frontend baru, 1120 di awal lalu 560 | 7,2% |

- **FeedTest** (Qahtani An-Naba): Salah palsu bersih 1/173 → 0/173 (kata "عَمَّ"). Pada rekaman dengan kesalahan,
  Salah palsu 3 → 2, kesalahan ditandai tetap 17/18, dan suara koreksi naik 12 → 13 dari 18.
- **Harness** (3.579 kata, Lancar):
  - Salah palsu 2,0% → 1,9%, di kata pertama 6 → 5;
  - deteksi tetap: lompat 45/46, terlewat 58/60, salah kata 57/60;
  - harga logat baru: kata salah yang dibunyikan 43 → 41 dari 60 (dua kata pengganti kini hanya diberi tanda merah).

## Batasan

- Sesi Al-Fatihah 2026-12-07 macet 16 detik di akhir ayat 2 walau suara terdengar. Audionya tidak tersimpan, jadi
  penyebabnya belum diketahui. Mulai sekarang build debug menyimpan audio sesi untuk kasus seperti ini.
- Pasangan logat baru belum diuji dengan suara penutur Indonesia. Harness dan feed memakai qari Arab.
- Bila pengguna mengunci HP di tengah sesi, mikrofon tetap sunyi. Sesi tidak dihentikan otomatis.
