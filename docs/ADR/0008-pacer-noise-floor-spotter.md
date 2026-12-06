# ADR 0008 · Pacer langkah inferensi, noise floor adaptif, AyahSpotter

- Status: diterima (2026-12-06)

## Konteks

Uji membaca sungguhan di Note 9: posisi dan tanda koreksi tertinggal sampai 2 ayat, dan jedanya terus bertambah.
Penyebab yang paling mungkin adalah antrean audio. Murojaah memakai antrean tanpa batas dengan tik tetap
(320 ms, ±67% real-time saat HP dingin). Saat HP hangat, inferensi ±2× lebih lambat, sehingga tiap tik butuh waktu
lebih lama dari tiknya dan antrean tumbuh tanpa batas.

Model streaming menerima langkah 160, 560, dan 1120 ms dengan cache yang sama. Uji Python dengan langkah campuran di
tengah stream menghasilkan kesalahan token 50,3%, di antara langkah 560 saja (49,7%) dan 160 saja (51,4%). Jadi ukuran
langkah boleh berganti kapan saja.

## Keputusan

1. **Mic dibaca per 80 ms** (satu frame model). Loop inferensi menggabungkan potongan menjadi langkah 160, 560, atau
   1120 ms. **`Pacer`** memilih ukurannya per panggilan:
   - Awalnya, langkah terkecil yang bebannya ≤ 60% menurut biaya hasil pemanasan.
   - Kalau ada ≥ 2 langkah audio dalam antrean: langkah terbesar yang muat, untuk menguras antrean.
   - Kalau tertinggal lebih dari 1 langkah selama 3 langkah berturut-turut: naik satu ukuran.
   - Kalau tenang selama 25 langkah dan langkah lebih kecil akan memakai ≤ 75% real-time pada kecepatan HP sekarang:
     turun satu ukuran.
   - Kecepatan HP sekarang (`slow`) = EMA biaya terukur dibagi biaya pemanasan.
2. **Log sesi lokal** (build debug): satu baris JSON per langkah (waktu, audio, ukuran langkah, biaya, lag, antrean,
   dBFS, noise floor, penanda, kata terbaca) dan per event. Tanpa audio. Lokasinya
   `/sdcard/Android/data/app.lisan.debug/files/sessions/`, dan 10 file terbaru disimpan.
   Ringkasannya: `tools/session_log.py`.
3. **Noise floor adaptif:** level potongan paling sepi dalam ~3,2 s terakhir, dihaluskan. Sebuah potongan dihitung
   "suara" kalau > floor + 10 dB. Menggantikan ambang tetap −45 dBFS.
4. **Posisi untuk logika diam** = kata terkonfirmasi terakhir, kalau ada tepat di depan jalur. Di akhir ayat, jalur
   diam di kata terakhir, dan kata itu baru "diputuskan" ketika kata berikutnya dimulai. Dulu ini membuat akhir ayat
   terlihat seperti tengah ayat.
5. **Petunjuk akhir ayat:** diam ≥ 4 s → huruf awal ayat berikutnya; +2 s → suara qari 2–3 kata awal; +3 s → ayat
   ditampilkan. Ambangnya bisa diatur. Setelah ayat terakhir rentang dibaca + diam 1,5 s, sesi selesai dan Ringkasan
   tampil.
6. **`AyahSpotter`:** sejak kata terakhir yang terkonfirmasi, awal 4 kata dari setiap awal ayat di rentang, plus
   lanjutan yang diharapkan, diskor dengan Viterbi CTC atas log-prob penuh, relatif terhadap "ucapan apa pun". Kalau
   sebuah awal ayat lain unggul ≥ 3 nat dengan ≥ 2 token, posisi pindah ke sana.

## Hasil

- Simulasi pacer (`PacingTest`), sesi 5 menit dengan HP 2,2× lebih lambat dari detik 60 sampai 200: lag maksimum
  < 1 s, langkah naik saat panas, lalu kembali ke 160 ms saat dingin.
- Pemulihan posisi sesudah lompat ayat (harness, waktu audio dari akhir kata terakhir sebelum lompat):
  p50 2,2 s → **1,4 s**, p95 3,9 s → 3,3–3,9 s. Batas bawah dengan model ini ±1,2 s: token pertama baru keluar
  ±0,5 s setelah kata dimulai. Target ≤ 1 s belum tercapai.
- Akurasi harness tidak berubah (alarm palsu 2,7–3,0%).
