# STATUS · M1 native (2026-12-06)

Branch `native-m1`, belum di-push. Semua angka HP di sini diukur di **Galaxy Note 9 (SM-N960F, Android 10)** dan
tidak dibandingkan dengan angka A52 di M0.

## Ringkas

- APK debug (`app.lisan.debug`) sudah terpasang di Note 9. Onboarding, Beranda, Pengaturan, dan layar Murojaah
  terbuka tanpa crash. Pipeline mic → model → penyelaras berjalan real-time dengan chunk 560 ms.
- Suara koreksi (lewat Petunjuk tingkat 2) diputar, mic digate selama pemutaran, lalu kembali menyimak.
- **Belum pernah diuji dengan bacaan sungguhan ke mic HP.** WAV uji yang diputar dari speaker laptop tidak sampai ke
  mic HP: level hanya −69 dBFS, setara derau ruangan. Lihat daftar uji di bawah.

## Yang jalan

| Bagian | Keterangan |
| --- | --- |
| Model | FastConformer streaming, dikuantisasi ulang (MatMul int8), ORT 1.32 CPU, 4 thread, chunk 560 ms (ADR 0005) |
| Frontend mel | Kotlin, sama dengan rujukan Python (selisih < 2·10⁻³, `FrontendTest`) |
| Penyelaras | Viterbi CTC online atas kata yang diharapkan: lewat 1–2 kata, ulangan, potong di tengah kata, pencari posisi trigram |
| Sesi | Ragu/Salah, koreksi suara Langsung / Di akhir ayat / Mati, gating mic, barge-in fade 30 ms, ulangan, koreksi diri, petunjuk 3 tingkat, Ketat/Lancar |
| UI | Onboarding, Beranda (langit 5 waktu), Pilih rentang, Murojaah, Ringkasan, Pengaturan, Tentang, overlay debug |
| Data | Juz 30: 564 ayat, 2308 kata, font QCF per halaman, audio per kata Opus 32 kbps (ADR 0004) |
| Penyimpanan | Riwayat sesi dan jadwal di SQLDelight lokal. Rekaman hanya di memori untuk tombol "Bacaanmu" |
| Privasi | APK tidak punya izin INTERNET (dihapus dari manifest ORT) |
| Rilis | `dist/lisan-release.apk` (bertanda tangan) dan `dist/lisan-debug.apk`. Catatan rilis di `docs/RELEASE_NOTES-0.1.0.md`, belum di-upload |

## Angka terukur (Note 9)

| Metrik | Hasil |
| --- | --- |
| Inferensi per tik 560 ms, bench file, HP dingin | p50 129 ms (23%) |
| Inferensi per tik di aplikasi, mic live, HP hangat (core besar 1,26 GHz) | p50 250–270 ms, p95 ±340 ms |
| Capture → keputusan per tik di aplikasi | p50 ±270 ms, p95 ±350 ms |
| Penyelaras per tik | p50 2–5 ms, p95 7–15 ms |
| Capture → read di `AudioRecord` | 0,3–0,8 ms |
| Play → sampel koreksi pertama keluar | p50 16,8 ms, p95 23,6 ms |
| Memori (PSS) | ±52 MB saat start, 65–85 MB di akhir sesi bench |
| Salin model saat pertama dibuka | ±1 s (166 MB) |

Kondisi yang membuat inferensi 8–25× lebih lambat: **Battery Saver aktif**, atau **layar mati/terkunci** (Android
memindahkan aplikasi ke core kecil).

## Target §6 vs hasil

Latensi deteksi diukur di harness offline (log-prob model di 560 ms ditambah waktu tunggu chunk ditambah inferensi
129 ms). Di HP hangat, tambahkan ±140 ms.

| Metrik §6 | Target | Hasil | Status |
| --- | --- | --- | --- |
| Akhir kata → kata terbuka | ≤ 150 ms p50 | p50 310 ms, p95 1383 ms | ❌ |
| Awal penyimpangan → Ragu | ≤ 200 ms p50 | p50 ±1,07 s (sampel sedikit, lihat bawah) | ❌ |
| Salah terkonfirmasi → suara koreksi terdengar | ≤ 40 ms p50 | p50 16,8 ms | ✅ |
| Awal penyimpangan → suara koreksi terdengar | ≤ 400 ms p50 | p50 ±2,3 s (Salah), p95 ±5,0 s | ❌ |
| UI 60 fps saat model berjalan | 60 fps | belum diukur. Secara visual animasi mic mulus, inferensi berjalan di thread terpisah | ? |

**Penyebab**
1. **Chunk 560 ms.** Audio baru diproses setelah satu chunk penuh: rata-rata menunggu ±280 ms, ditambah inferensi.
   160 ms tidak lolos di Note 9 (65% > 60%, ADR 0005).
2. **Keputusan Salah menunggu bukti.** Penyelaras baru yakin sebuah kata salah atau terlewat setelah kata berikutnya
   terdengar. Kalau diputuskan lebih cepat, alarm palsu naik. Grid search memilih ambang yang menjaga alarm palsu
   ≤ 5%.
3. Ragu dan Salah memakai ambang yang sama (−4), jadi tanda Ragu jarang muncul sendiri. Angka latensinya hanya
   berasal dari sedikit sampel.

**Opsi**
- HP lebih baru (A76+ dengan `asimddp`) kemungkinan sanggup chunk 160 ms. Sambungan `AcousticModel` sudah siap.
- Model streaming yang lebih kecil, ditukar lewat `AcousticModel` tanpa menyentuh penyelaras.
- Pemeriksa tingkat 2 (§5.4) untuk memutuskan Salah lebih cepat di kata terakhir. Belum dicoba.

## Harness offline §8 (326 kasus, `HarnessTest`)

| Ukuran | Hasil | Target |
| --- | --- | --- |
| Recall kata terlewat | 96% (58/60) | ≥ 90% ✅ |
| Recall kata tertukar | 96% (58/60) | ≥ 90% ✅ |
| Recall lompat ayat | 93% (43/46) | — |
| Alarm palsu Salah pada kata benar | 3,2% (dari 2659 kata) | ≤ 5% ✅ |
| Alarm palsu Ragu | 8,1% | — |
| Ulangan memicu suara koreksi | 13/60 kasus. Hanya 4 yang mengenai bagian yang diulang; sisanya alarm palsu umum di kasus yang sama | 0 ❌ |
| Harakat ditukar | **tidak diuji** (tidak bisa disintesis dari audio per kata) | — |

## Yang belum atau tidak pasti

- **Bacaan sungguhan ke mic HP belum diuji**, termasuk uji loopback (suara koreksi tidak boleh terbaca sebagai
  bacaan). Gating berbasis waktu capture sudah ada dan teruji di unit test (`correctionAudioPickedUpByMicIsIgnored`).
- **Harakat:** teks decode di HP kadang kehilangan harakat dibanding Python (kernel int8 ARM). Dampaknya ke Mode Ketat
  belum diukur.
- **Lisensi redistribusi audio per kata** (audio.qurancdn.com) belum dikonfirmasi. Lihat ADR 0004 sebelum rilis
  publik. Model berlisensi CC BY-NC 4.0, jadi rilis harus tetap non-komersial.
- **iOS:** target `iosMain` ada, tetapi belum pernah dikompilasi (butuh Mac).
- "Nada pelan saat salah" belum ada. Daftar selisih desain lain ada di `design/DESIGN_GAPS.md`.
- Ukuran APK 274 MB. Dua ABI (arm64 dan armv7) masing-masing membawa ORT.

## Catatan lingkungan

- **Keystore rilis:** `%USERPROFILE%\.lisan\lisan-release.jks`, dengan password di
  `%USERPROFILE%\.lisan\signing.properties`. **Backup kedua file ini.** Tanpa keduanya, update APK tidak bisa
  ditandatangani dengan kunci yang sama. Build rilis membaca file itu secara otomatis.
- Unit test Gradle gagal (ClassNotFound) kalau dijalankan dari path yang mengandung apostrof (`muroja'ah`).
  Jalankan dari drive pengganti: `subst L: "D:\MASTER-Prompt-AI\muroja'ah\lisan"` lalu `gradle -p L:/ ...`.
- Junction `D:\lisan-ws` sisa percobaan tidak bisa saya hapus. Hapus sendiri dengan `rmdir D:\lisan-ws`. Ini hanya
  menghapus junction, bukan isi repo.
- Di Note 9 saya **mematikan Battery Saver** untuk pengujian dan membiarkannya mati supaya uji malam ini tidak
  melambat. Nyalakan lagi lewat panel cepat kalau perlu. `svc power stayon` sudah dikembalikan.

## Langkah berikutnya

1. Uji membaca sungguhan (daftar di bawah). Hasilnya menentukan ambang Ragu/Salah berikutnya.
2. Kurangi koreksi palsu di ulangan: setelah jeda napas, tunda keputusan Salah sampai pencari posisi selesai.
3. Ukur fps UI (`dumpsys gfxinfo`) dan latensi akhir kata → terbuka dengan bacaan live.
4. Konfirmasi lisensi audio per kata sebelum upload ke GitHub Releases.

## Daftar uji dengan membaca sungguhan (Note 9)

Siapkan: Battery Saver mati, layar tetap menyala, speaker HP (bukan Bluetooth). Overlay debug bisa dinyalakan dengan
mengetuk judul Pengaturan 5 kali.

1. [ ] **Bacaan lancar.** Baca An-Naba 1–10 dengan benar. Kata terbuka berurutan dari kanan, tanpa tanda merah dan
       tanpa suara koreksi.
2. [ ] **Kata terlewat.** Baca 78:9 tanpa "نَوْمَكُمْ". Kata itu jadi merah/terlewat, suara qari memutar kata itu,
       dan mic berlabel "Dijeda sebentar" selama pemutaran.
3. [ ] **Kata tertukar.** Ganti satu kata di 78:14 dengan kata lain. Muncul tanda Salah dan koreksi suara.
4. [ ] **Loopback.** Saat koreksi berbunyi dari speaker, diam saja. Kata berikutnya tidak boleh ikut terbuka oleh
       suara qari.
5. [ ] **Barge-in.** Saat koreksi berbunyi, langsung lanjut membaca. Suara koreksi berhenti halus dan bacaan
       tetap disimak.
6. [ ] **Ulangan.** Berhenti napas di tengah ayat, lalu ulang 2–4 kata sebelumnya. Tidak boleh ada suara koreksi.
7. [ ] **Koreksi diri.** Salah satu kata lalu segera benarkan dalam ±1,5 detik. Di ringkasan tercatat sebagai
       "dikoreksi sendiri".
8. [ ] **Petunjuk.** Diam di tengah ayat, lalu ketuk Petunjuk 3 kali: huruf awal, suara kata, lalu seluruh ayat.
9. [ ] **Lompat.** Dari ayat 3 langsung ke ayat 20. Penanda posisi pindah tanpa deretan tanda salah.
10. [ ] **Mode Lancar vs Ketat.** Ubah satu harakat dengan sengaja. Di Lancar tidak ditandai, di Ketat sebaiknya
        ditandai. Catat hasilnya, karena bagian ini belum terukur.
11. [ ] **Ringkasan.** Tombol "Bacaanmu" memutar rekaman Anda, dan "Yang benar" memutar qari.
12. [ ] **Sesi panjang.** Baca 1 halaman penuh (±5 menit). Di overlay debug, `capture→decision p95` harus tetap
        < 560 ms, dan HP tidak boleh tertinggal.
