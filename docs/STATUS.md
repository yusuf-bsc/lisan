# STATUS · M1 native (2026-12-06, siang)

Branch `native-m1`, belum di-push. Semua angka HP di sini diukur di **Galaxy Note 9 (SM-N960F, Android 10)** dan
tidak dibandingkan dengan angka A52 di M0.

## Ringkas

- APK debug terbaru terpasang di Note 9. Onboarding, Beranda, Pengaturan, dan Murojaah berjalan tanpa crash.
- **Tik sekarang 320 ms** bila HP sedang dingin; kalau HP hangat atau tertahan termal, tik otomatis 560 ms (lihat
  "Chunk 320 ms").
- **Hasil uji membaca sungguhan belum saya terima.** Template yang dikirim masih kosong. Bacaan ke mic HP juga belum
  pernah saya uji sendiri, karena speaker laptop tidak sampai ke mic HP (−69 dBFS).
- **Koreksi atas laporan sebelumnya:** alarm palsu 3,2% di STATUS lama hanya berlaku untuk audio sintetis per kata.
  Pada ayat natural yang dibaca benar, angkanya **11,6%**. Sekarang turun ke 4,0–4,6% (lihat tabel).

## Perbandingan sebelum/sesudah (harness §8, Mode Ketat)

"Sebelum" adalah kode commit `1422348`, dijalankan pada set harness yang sama.

| Ukuran | Sebelum (560 ms) | Sesudah, 560 ms | Sesudah, 320 ms | Target |
| --- | --- | --- | --- | --- |
| Recall kata terlewat | 96% | 95% | 91% | ≥ 90% |
| Recall kata tertukar | 96% | 96% | 93% | ≥ 90% |
| Recall lompat ayat | 93% | 95% | 100% | — |
| Alarm palsu Salah, semua kata benar | 5,7% | 3,2% | 3,0% | ≤ 5% |
| — ayat natural dibaca benar | **11,6%** | 4,0% | 4,6% | ≤ 5% |
| — natural + jeda napas (tanpa ulangan) | 15,4% | 4,8% | 6,6% | ≤ 5% |
| — ulangan natural | 20,2% | 6,3% | 6,3% | ≤ 5% |
| Alarm palsu Ragu | 11,6% | 5,6% | 4,6% | — |
| **Bunyi akibat ulangan** (vs kontrol, 40 kasus natural) | **10/40** | 4/40 | 4/40 | 0 |
| Latensi Salah p50 / p95 | 2319 / 4983 ms | 1883 / 4219 ms | **1659** / 4578 ms | ≤ 400 ms |
| — kata terlewat p50 | 1567 ms | 1776 ms | 1395 ms | |
| — kata tertukar p50 | 2539 ms | 1939 ms | 1873 ms | |
| Akhir kata → kata terbuka p50 / p95 | 310 / 1383 ms | 318 / 1443 ms | **241** / 1370 ms | ≤ 150 ms |
| Inferensi per tik (bench dingin, Note 9) | 129 ms / 560 | 111 ms / 560 (20%) | 158 ms / 320 (49%) | ≤ 60% |
| Ukuran APK rilis | 274 MB | 248 MB (arm64 saja) | | |

Latensi dihitung sebagai: kejadian, lalu menunggu tik selesai, lalu inferensi bench dingin. Di HP hangat, tambahkan
waktu inferensi yang lebih lama (lihat "Chunk 320 ms").

**Set harness:**
- 326 kasus sintetis.
- 40 ayat natural utuh.
- 40 ulangan natural: audio ayat Qahtani/Husary dipotong di batas kata hasil forced alignment, dengan jeda napas
  700 ms, lalu mengulang 2–6 kata.
- 40 pasangan kontrolnya (`pause_nat`): audio dan jeda yang sama, tanpa ulangan.

"Bunyi akibat ulangan" adalah kasus ulangan yang memutar suara pada kata yang **tidak** berbunyi di pasangan
kontrolnya. Bunyi lain di kasus ulangan adalah alarm palsu umum.

## 1. Ulangan tidak boleh memicu suara (target 0/40): 10 → 4, belum 0

Yang dikerjakan (ADR 0007):
- **Skor kata Salah = rata-rata token**, bukan token terburuk. Ini penyumbang terbesar, karena sebagian besar "bunyi
  saat ulangan" ternyata alarm palsu pada bacaan bersambung.
- **Petunjuk otomatis hanya saat mic sepi** (< −45 dBFS). Model kadang mengeluarkan blank untuk bagian yang diulang,
  dan dulu itu dibaca sebagai macet sehingga petunjuk tingkat 2 berbunyi.
- **Penahanan sesudah jeda napas** (≥ 1,1 s): Salah/terlewat untuk kata sesudah jeda dan suara lompatan posisi
  menunggu 2 kata berikutnya terkonfirmasi, lalu dicek ulang. Efek terukurnya kecil (4/40 dengan maupun tanpa
  penahanan). Ini saya laporkan apa adanya.

Sisa 4 kasus adalah kesalahan jalur penyelaras: ulangan terlambat dikenali sehingga kata sesudahnya dianggap
tertukar. Menurunkan penalti ulangan (2, 4) dan menaikkannya (9) tidak membantu. Langkah berikutnya yang
masuk akal: membuat aturan dini dan pelepasan penahanan sadar bahwa pengguna sedang mengulang, lalu menguji dengan
ulangan sungguhan dari mic.

## 2. Mempercepat Salah: 2319 → 1883 ms (560) / 1659 ms (320), alarm palsu tetap ≤ 5%

- **Salah dini di tengah kata:** kalau sejak kata terakhir yang terkonfirmasi terdengar ≥ 2 huruf yang bukan milik
  3 kata berikutnya maupun 7 kata ke belakang, Salah dinyatakan tanpa menunggu kata sesudahnya. Latensi kata tertukar
  turun dari 2539 ke 1939 ms. Batasannya: pengganti yang hurufnya mirip (mutasyabihat) tetap lewat jalur biasa.
- **Ragu dipisah dari Salah:** Ragu memakai token terburuk dengan ambang −6 dan tidak pernah berbunyi. Salah memakai
  rata-rata token dengan ambang −6.
- **Perubahan perilaku:** harakat tertukar di Mode Ketat kini menjadi **Ragu** (oranye, tanpa suara), bukan Salah.
  Penyebabnya, satu harakat hanya satu token, dan harakat keluaran model di HP tidak cukup andal untuk memutar
  koreksi. Kalau pemilik produk ingin harakat tetap berbunyi, kita butuh data uji harakat sungguhan dulu.
- **Pemeriksa tingkat 2 tidak dibuat.** Tidak ada model full-context, dan Note 9 tidak punya sisa CPU untuk
  inferensi kedua (tik 320 ms sudah memakai ±67% di aplikasi).
- Target ≤ 400 ms tetap jauh. Separuh latensi adalah durasi kata itu sendiri: Salah baru pasti setelah kata yang
  keliru mulai terdengar cukup panjang.

## 3. Chunk 320 ms: lolos di bench, dipakai dengan kalibrasi

| Note 9, 4 thread, model int8 MatMul | p50 per tik | % tik |
| --- | --- | --- |
| Bench file 160 ms, dingin | 77 ms | 48% |
| Bench file 320 ms (2×160), dingin | 158 ms | 49% ✅ |
| Bench file 560 ms, dingin | 111 ms | 20% |
| Mic live 90 s, langkah 160 ms, BenchActivity | 92 ms (p95 104, maks 155), tanpa tumpukan | 58% |
| **Aplikasi, 90 s, tik 320 ms:** inferensi per langkah 160 | 102 ms (p95 143) | |
| **Aplikasi, 90 s, tik 320 ms:** capture → keputusan | **215 ms (p95 252)** | 67% |
| Pagi tadi, aplikasi, HP hangat (1,26 GHz), tik 560 | 250–270 ms | 48% |

Angka hari ini lebih cepat daripada ADR 0005 (104/210 ms) karena Battery Saver mati dan HP dingin.

**Risiko:** saat HP hangat, inferensi ±2× lebih lambat. Tik 320 ms (±204 ms di aplikasi saat dingin) bisa menjadi
±430 ms, lebih lama dari tiknya, dan antrean audio akan terus menumpuk. Karena itu aplikasi **mengukur langkah
160 ms saat pemanasan model**. Kalau p50 ≤ 96 ms (60% dari 160), tik 320 ms dipakai; kalau tidak, 560 ms. Pengukuran
terakhir: 76 ms → 320 ms. Overlay debug dan Pengaturan menampilkan tik yang terpilih.

Yang belum tertangani: HP yang memanas **di tengah** sesi panjang tetap memakai 320 ms. Uji 12 di bawah memeriksa
hal ini.

## 4. APK lebih kecil: 274 → 248 MB

Rilis sekarang hanya arm64-v8a (HP 32-bit tidak didukung). Sisa ukuran terbesar adalah model (166 MB). Opsi
berikutnya, belum dicoba: menyimpan bobot Conv sebagai int8 dengan `DequantizeLinear` yang di-fold ke fp32 saat
model dimuat. File model bisa turun ke ±125 MB, tetapi perlu diverifikasi bahwa ORT benar-benar mem-fold-nya dan
kecepatannya tidak turun.

## Angka terukur lain (Note 9)

| Metrik | Hasil |
| --- | --- |
| Play → sampel koreksi pertama keluar | p50 16,8 ms, p95 23,6 ms |
| UI selama sesi (gfxinfo, 90 s, tik 320) | frame p50 12 ms, p90 23 ms, p99 40 ms, janky 32,7%: **60 fps belum tercapai** |
| Penyelaras per tik | p50 0,4–5 ms |
| Capture → read `AudioRecord` | 0,3–0,8 ms |
| Memori (PSS) | ±52 MB saat start, 65–85 MB di akhir bench mic |

Kondisi yang membuat inferensi 8–25× lebih lambat: **Battery Saver aktif**, atau **layar mati/terkunci**.

## Target §6 vs hasil (tik 320 ms)

| Metrik §6 | Target | Hasil | |
| --- | --- | --- | --- |
| Akhir kata → kata terbuka | ≤ 150 ms p50 | 241 ms | ❌ |
| Awal penyimpangan → Ragu | ≤ 200 ms p50 | ±1,5 s (sampel sedikit; Ragu jarang mendahului Salah) | ❌ |
| Salah → suara koreksi terdengar | ≤ 40 ms p50 | 16,8 ms | ✅ |
| Awal penyimpangan → suara koreksi | ≤ 400 ms p50 | 1659 ms | ❌ |
| UI 60 fps | 60 fps | janky 32,7% | ❌ |

## Yang belum atau tidak pasti

- Bacaan sungguhan ke mic HP dan uji loopback belum diuji. Gating suara koreksi teruji di unit test.
- Ambang level mic −45 dBFS belum diuji di ruangan sungguhan. Ruang uji tadi siang berada di −56 dBFS, jadi ruangan
  yang lebih bising bisa membuat petunjuk otomatis tidak pernah muncul.
- Lisensi redistribusi audio per kata belum dikonfirmasi (ADR 0004). Model CC BY-NC 4.0.
- iOS belum pernah dikompilasi.

## Catatan lingkungan

- **Keystore rilis:** `%USERPROFILE%\.lisan\lisan-release.jks` + `%USERPROFILE%\.lisan\signing.properties`. **Backup.**
- Unit test Gradle harus dijalankan dari `subst L:` (apostrof di path). Ketika mengulang harness tanpa mengubah kode,
  pakai `--rerun`, karena hasil test diambil dari build cache.
- Membuat ulang harness: `tools/make_harness.py` lalu `tools/make_harness.py natural`. Untuk set 320 ms, set
  `LISAN_CHUNK_MS=320`.
- Junction `D:\lisan-ws` masih ada; hapus dengan `rmdir D:\lisan-ws`.
- Di Note 9 Battery Saver masih mati; `svc power stayon` sudah dikembalikan. Klip bench sudah di-push ulang ke folder aplikasi debug. Mode default
  aplikasi debug sempat berubah ke Lancar karena ketukan otomatis yang meleset, dan sudah saya kembalikan ke Ketat.

## Daftar uji dengan membaca sungguhan (Note 9)

Siapkan: Battery Saver mati, layar tetap menyala, speaker HP. Overlay debug: ketuk judul Pengaturan 5 kali. Catat
"chunk" di overlay (320 atau 560).

1. [ ] **Bacaan lancar.** An-Naba 1–10 dibaca benar. Kata terbuka berurutan dari kanan, tanpa merah, tanpa suara.
2. [ ] **Kata terlewat.** 78:9 tanpa "نَوْمَكُمْ". Kata itu terlewat, suara qari diputar, mic "Dijeda sebentar".
3. [ ] **Kata tertukar.** Ganti satu kata di 78:14 dengan kata yang jauh berbeda. Salah dan suara koreksi seharusnya
       muncul sebelum Anda selesai mengucapkan kata berikutnya.
4. [ ] **Loopback.** Diam saat koreksi berbunyi. Kata berikutnya tidak boleh ikut terbuka.
5. [ ] **Barge-in.** Lanjut membaca saat koreksi berbunyi. Suara berhenti halus.
6. [ ] **Ulangan.** Jeda napas di tengah ayat, lalu ulang 2–4 kata. Tidak boleh ada suara. Catat berapa kali dari
       10 percobaan.
7. [ ] **Koreksi diri** dalam ±1,5 s tercatat "dikoreksi sendiri".
8. [ ] **Petunjuk.** Diam di tengah ayat. Petunjuk otomatis muncul setelah ±3 s, **hanya kalau ruangan cukup sepi**.
       Catat dBFS di overlay saat diam.
9. [ ] **Lompat** dari ayat 3 ke ayat 20: penanda pindah tanpa deretan tanda salah.
10. [ ] **Harakat.** Ubah satu harakat. Di Ketat seharusnya **oranye (Ragu), tanpa suara**. Di Lancar tidak ditandai.
11. [ ] **Ringkasan.** "Bacaanmu" dan "Yang benar" berbunyi.
12. [ ] **Sesi panjang.** Satu halaman penuh (±5 menit). `capture→decision p95` di overlay harus tetap < nilai chunk.
        Kalau melewatinya, HP tertinggal dan tik 320 ms tidak aman tanpa fallback di tengah sesi.
