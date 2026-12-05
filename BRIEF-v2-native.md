# BRIEF v2 — Lisan (Android native, Kotlin Multiplatform)

> Brief ini **menggantikan BRIEF.md** untuk semua keputusan arsitektur. Bagian BRIEF.md yang tidak bertentangan (perilaku "seperti guru", format mushaf, koreksi suara, ulangan) tetap berlaku dan dirangkum ulang di sini. Desain ada di `design/` (mulai dari `design/HANDOFF.md`). Hasil M0 ada di `docs/M0-laporan.md`.

---

## 0. Cara kerja malam ini

- **Kerjakan otomatis sampai selesai.** Target sesi ini kira-kira 85% aplikasi: APK Android yang bisa dipakai murojaah Juz 30 secara offline, dengan deteksi kesalahan realtime dan koreksi suara.
- **Jangan berhenti untuk minta persetujuan** kecuali untuk:
  - blocker yang benar-benar butuh saya (kredensial, keputusan lisensi, perangkat keras),
  - hasil benchmark yang gagal total (lihat §3).
  Untuk keputusan teknis kecil, pilih yang paling masuk akal, catat di `docs/ADR/`, lalu lanjut.
- **Semua yang tertulis di brief ini wajib.** Selain itu, jangan menambah fitur atau abstraksi yang tidak diminta.
- Kerjakan di branch `native-m1` dengan **commit per langkah**. Jangan push.
- Di akhir sesi tulis `docs/STATUS.md`: apa yang jalan, apa yang belum, angka terukur, langkah berikutnya, dan daftar uji yang harus saya lakukan dengan membaca sungguhan.
- HP uji acuan: **Samsung Galaxy Note 9 (SM-N960F, Exynos 9810, Android 10)**, tersambung lewat adb. Note 9 menggantikan A52 (keputusan pemilik produk, 2026-12-05). Setiap kali brief ini menyebut "A52", artinya Note 9.
  - Kriteria lolos/gagal §3 berlaku untuk Note 9.
  - Semua angka diberi label "Note 9" dan tidak dibandingkan langsung dengan angka A52 di M0.
  - `minSdk` 29: semua API audio dan media harus jalan di Android 10.

## 1. Keputusan yang sudah dikunci

| Hal | Keputusan |
|---|---|
| Model akustik | `yousifgamalo/quran-asr-onnx` → `streaming/fastconformer_quran_streaming_int8.onnx` (CC-BY-NC-4.0, cache-aware, 0 ms lookahead). Model full-turn `fastconformer_quran_int8.onnx` boleh dipakai sebagai pemeriksa tingkat 2 kalau terbukti perlu. |
| Lisensi | Lisan **gratis selamanya**, tanpa iklan, langganan, atau fitur berbayar. Atribusi model (CC-BY) di layar "Tentang" dan README. |
| Referensi | `github.com/Yousif-GO/quran-teacher` (GPL-3.0): boleh dipelajari, **jangan menyalin kode**. |
| Platform | Android dulu, distribusi APK lewat GitHub Releases. iOS menyusul. |
| Arsitektur | **Kotlin Multiplatform** + **Compose Multiplatform**. Tidak ada Rust, tidak ada WebView, dan tidak ada PWA. Kode M0 web disimpan sebagai referensi, jangan dihapus. |
| Privasi | Semua pemrosesan suara di perangkat. Tidak ada request jaringan saat murojaah. Rekaman dan output model tidak pernah dikirim atau dikumpulkan. |
| Posisi produk | **Alat bantu latihan**, bukan penilai. Jangan memakai kata "sah", "lulus", sertifikat, atau vonis tajwid. Tampilkan teks "Lisan adalah alat bantu latihan. Penilaian bacaan tetap pada guru Anda." di onboarding dan ringkasan. |

## 2. Struktur proyek

```
shared/commonMain   penyelaras, logika sesi (ragu/salah/ulangan/koreksi/petunjuk), model data mushaf,
                    state UI, jadwal sederhana, semua UI Compose
shared/androidMain  actual: mic, pemutar koreksi, runtime model (ONNX Runtime Android)
shared/iosMain      target kosong yang bisa dikompilasi nanti di Mac (jangan dikerjakan sekarang)
androidApp          entry point Android
tools/              skrip unduh/siapkan data, pangkas audio, benchmark
```

expect/actual dibuat setipis mungkin: `AudioInput`, `CorrectionPlayer`, `AcousticModel`.

## 3. Langkah 1 — benchmark cepat (maksimal ~1–2 jam)

1. Pasang toolchain tanpa Android Studio kalau bisa: JDK 17, Android SDK cmdline-tools, platform 35, build-tools, dan Gradle wrapper.
2. Buat APK benchmark minimal: mic live + file WAV → model E streaming di A52. Ukur latensi per chunk untuk 160 / 320 / 560 ms, RTF, memori, latensi mic→token, dan latensi pemutar koreksi.
3. Pilih ukuran chunk terkecil yang lolos:
   - **Lolos:** latensi per chunk ≤ 60% durasi chunk (agar tidak tertinggal), dan latensi deteksi total masuk akal (target ideal di §6).
   - **Kalau 160 ms gagal** tapi 320 ms lolos, pakai 320 ms dan lanjut.
   - **Kalau semua gagal**, berhenti dan lapor.
4. Catat angkanya di `docs/M0-laporan.md`, bagian "Native A52", lalu **langsung lanjut ke Langkah 2**.

## 4. Data (Juz 30, dibundel di APK)

- Halaman Madinah 582–604. Data per kata: `id`, `verse_key`, `position`, `page_number`, `line_number`, `char_type_name`, `code_v2`, `text_uthmani`. Font QCF V2 per halaman p582–p604, dan audio qari per kata (word-by-word) Juz 30.
- **Sumber utama:** Quran Foundation Content API, dengan kredensial dari `.env` (`QF_CLIENT_ID`, `QF_CLIENT_SECRET`, `QF_ENV`). Data hanya diambil lewat skrip `tools/` di PC, bukan dari aplikasi.
- **Kalau kredensial kosong atau belum aktif, jangan berhenti.** Pakai sumber terbuka yang setara, misalnya Quranic Universal Library (qul.tarteel.ai), yang menyediakan layout mushaf, font QCF, dan audio per kata. Cek dan catat lisensi atau syarat atribusinya di `docs/ADR/`.
- **Audio per kata:** pangkas hening di awal (temuan M0: 27–230 ms) dan di akhir. Normalisasi volume. Simpan sebagai PCM/OGG kecil di assets.
- Struktur data dibuat sudah siap untuk 30 juz (unduh per juz nanti), tapi malam ini cukup Juz 30.

## 5. Mesin realtime

### 5.1 Audio input
- Pakai Oboe/AAudio (lewat JNI kecil) atau `AudioRecord` dengan `VOICE_RECOGNITION` dan performance mode low-latency. Pilih yang latensinya lebih rendah di A52, lalu catat.
- Format 16 kHz mono. Echo cancellation aktif (`AcousticEchoCanceler` kalau tersedia).
- Thread audio dan inferensi terpisah dari UI.

### 5.2 Model
- ONNX Runtime Android dengan cache streaming (cache attention + conv) dibawa antar-chunk. Model dimuat sekali, lalu di-warm-up saat aplikasi dibuka.
- Pastikan output token/karakter model mencakup **harakat**. Kalau ternyata tidak, laporkan di `STATUS.md`, lalu turunkan deteksi harakat ke "eksperimental".

### 5.3 Penyelaras (Kotlin, commonMain, < 5 ms per langkah)
- Teks yang seharusnya dibaca sudah diketahui. Lakukan **verifikasi terhadap teks yang diharapkan**, bukan pengenalan bebas.
- Tokenisasi kata yang diharapkan dengan tokenizer model. Pakai log-prob CTC untuk **alignment online dengan beam kecil** terhadap jendela kata.
- Jalur yang diizinkan:
  - lanjut (kata berikutnya),
  - substitusi (kata lain atau harakat beda),
  - deletion (kata terlewat),
  - insertion,
  - **ulangan** (lihat 5.5).
- Deteksi dini di tengah kata. Konfirmasi kata benar begitu token terakhir kata teralign dengan keyakinan cukup.
- **Pencari posisi** (awal sesi dan lompat jauh): indeks n-gram token untuk Juz 30. Untuk pasangan mutasyabihat, beri pesan khusus. Contoh di desain: At-Takatsur 3 vs An-Naba' 4.

### 5.4 Dua tingkat tanda + koreksi suara
- **Ragu (kuning):** muncul seketika saat penyimpangan terdeteksi, dan bisa hilang sendiri. **Tidak pernah bersuara.**
- **Salah (merah):** dikonfirmasi setelah konteks cukup, atau saat kata berakhir. Ambangnya lebih tinggi. Boleh memakai pemeriksa tingkat 2 (model full-turn pada potongan pendek di sekitar kata), **hanya kalau** latensinya masih masuk akal. Ukur dulu.
- **Koreksi suara (fitur inti), mode default "Langsung":** saat Salah terkonfirmasi, putar rekaman qari kata yang benar:
  - kata terlewat → putar kata yang terlewat,
  - lompat ayat → putar 2–3 kata awal posisi yang benar.

  Audio dipre-decode di memori untuk halaman ini dan halaman berikutnya, lalu diputar dengan jalur latensi rendah.
- Selama audio koreksi diputar + ~200 ms ekor, input mic **tidak diumpankan ke penyelaras**. Model tetap jalan supaya state streaming tidak putus.
- Setelah koreksi, masuk mode **menunggu ulangan**:
  - ulangan yang benar → `corrected_after_listen`,
  - pengguna terus membaca tanpa mengulang → jangan putar koreksi berulang-ulang.
- Kalau pengguna terus membaca saat koreksi sedang diputar, hentikan koreksi dengan fade 30 ms.
- Mode lain: "Di akhir ayat" dan "Mati".
- Deteksi output Bluetooth, lalu tampilkan peringatan latensi.

### 5.5 Ulangan (waqaf lalu ibtida') — bukan kesalahan
- Mundur dianggap ulangan kalau titik mulainya:
  - sampai **7 kata** ke belakang dari posisi terjauh, atau
  - **awal ayat saat ini** (berapa pun panjangnya), atau
  - **awal ayat sebelumnya** kalau ayat itu ≤ 7 kata.
- Selama ulangan: tidak ada tanda salah, tidak ada suara, dan skor tidak berkurang. Penanda posisi baca ikut mundur.
- Bagian yang diulang **tetap dinilai**. Ulangan yang membenarkan kata yang tadi salah dicatat sebagai `self_corrected`.
- Untuk frasa berulang (misalnya An-Naba' 4–5), utamakan tafsiran "lanjut ke depan". Pindah ke tafsiran "ulangan" hanya kalau 2 kata berikutnya mengonfirmasinya.
- Mundur lebih jauh dari batas di atas ditangani pencari posisi, bukan dianggap salah.

### 5.6 Petunjuk dan koreksi diri
- **Petunjuk:** hening > 3 detik di tengah ayat **dan** belum mulai mengulang →
  - tingkat 1: huruf awal kata berikutnya (overlay teks Unicode KFGQPC Hafs dari `text_uthmani`),
  - tingkat 2: kata penuh + suara qari,
  - tingkat 3: sisa ayat.
- **Koreksi diri:** kalau pengguna membenarkan sendiri dalam ~1,5 detik, catat sebagai "dikoreksi sendiri".
- **Mode Ketat/Lancar:** Ketat = harakat ikut dinilai, dan nomor ayat disembunyikan secara default. Lancar = hanya kata yang dinilai.

### 5.7 Event (commonMain)
```kotlin
sealed interface RecitationEvent {
  val t: Long // timestamp audio dari sample counter
  data class WordConfirmed(val wordId: String, override val t: Long)
  data class WordSuspect(val wordId: String, val score: Float, override val t: Long)
  data class WordError(val wordId: String, val kind: ErrorKind, val heard: String?, override val t: Long) // SUBSTITUTION, HARAKAT, LETTER
  data class WordSkipped(val wordId: String, override val t: Long)
  data class WordInserted(val afterWordId: String, val heard: String?, override val t: Long)
  data class SelfCorrected(val wordId: String, override val t: Long)
  data class RepeatStarted(val fromWordId: String, val toWordId: String, override val t: Long)
  data class RepeatEnded(val wordId: String, override val t: Long)
  data class PositionJump(val from: String, val to: String, val mutasyabihat: Boolean, override val t: Long)
  data class Stall(val wordId: String, val level: Int, override val t: Long)
  data class CorrectionPlayed(val wordId: String, val audioStartT: Long, override val t: Long)
  data class RepeatedAfterCorrection(val wordId: String, override val t: Long)
}
```

## 6. Target latensi (ukur, jangan mengarang)

| Metrik | Target ideal |
|---|---|
| Akhir kata → kata terbuka di layar | ≤ 150 ms p50 |
| Awal penyimpangan → tanda Ragu | ≤ 200 ms p50 |
| Salah terkonfirmasi → suara koreksi mulai terdengar | ≤ 40 ms p50 |
| Awal penyimpangan → suara koreksi terdengar | ≤ 400 ms p50 |
| UI saat model berjalan | 60 fps |

Kalau target tidak tercapai dengan model E, laporkan angka sebenarnya di `STATUS.md`, beserta penyebab dan opsinya. Jangan menurunkan akurasi diam-diam demi mengejar angka.

## 7. UI (Compose Multiplatform, dari desain)

- Bangun dari `design/screens`, `tokens.json`, `components.md`, dan `HANDOFF.md`. Font UI Inter. Jangan mendesain ulang.
- **Layar:**
  - Onboarding: izin mic, unduh/siapkan (malam ini aset sudah dibundel, jadi tampilkan progres persiapan).
  - Beranda: langit 5 waktu otomatis sesuai jam, tanpa tombol profil.
  - Pilih rentang: surat/juz/halaman, malam ini Juz 30.
  - Murojaah: semua state, termasuk 2b Mengulang dan 8 Koreksi suara.
  - Ringkasan: tombol "Bacaanmu" dan "Yang benar" per kesalahan, plus teks alat bantu latihan.
  - Pengaturan: koreksi suara Langsung/Di akhir ayat/Mati, volume, mode Ketat/Lancar, sembunyikan nomor ayat, getar, ukuran teks.
  - Tentang: atribusi model, data, font, dan audio.
- **Mushaf:**
  - `LayoutDirection.Rtl`. Satu composable per kata, dengan glyph QCF V2 font halaman.
  - Data kata **tidak boleh di-reverse**. Kata pertama baris harus muncul di tepi kanan. Tambahkan test.
  - Baris justified sesuai `line_number`.
  - Kata tersembunyi tetap memakan lebar glyph aslinya (render transparan + bar placeholder).
  - Penanda posisi baca adalah lapisan terpisah.
- **State kata:** `hidden`, `revealed`, `suspect`, `error`, `skipped`, `self_corrected`, `hinted`, `correcting`, `corrected_after_listen`.
- Rekaman sesi disimpan lokal hanya untuk tombol "Bacaanmu" di ringkasan. Hapus saat sesi dihapus. Jangan pernah dipakai untuk melatih model.
- Riwayat dan jadwal sederhana (halaman yang sering salah muncul lebih dulu) disimpan di database lokal (SQLDelight atau Room KMP).

## 8. Instrumentasi dan uji

- **Overlay debug** (ketuk 5× judul di Pengaturan): latensi per tahap p50/p95, ukuran chunk, `outputLatency`, dan event terakhir.
- **Harness uji offline** (`tools/` atau unit test JVM): klip EveryAyah Juz 30 + kesalahan sintetis (kata terlewat, kata tertukar, harakat ditukar, lompat ayat, ulangan 2–6 kata setelah jeda napas). Laporkan:
  - recall per jenis kesalahan,
  - false alarm pada bacaan benar (termasuk bacaan dengan ulangan),
  - latensi deteksi.

  Target: recall kata salah ≥ 90%, false alarm ≤ 5%, ulangan tidak pernah memicu koreksi suara.
- **Unit test:** penyelaras (semua jalur), aturan ulangan, urutan RTL, dan state machine sesi.
- **Uji di A52:** pasang lewat adb, putar WAV uji lewat speaker laptop ke mic HP, dan uji loopback: suara koreksi tidak boleh terbaca sebagai bacaan pengguna.

## 9. Rilis

- Buat keystore rilis **di luar repo**, lalu beri tahu saya lokasinya untuk di-backup. Jangan commit keystore atau password.
- Hasilkan `lisan-debug.apk` (sudah terpasang di A52) dan `lisan-release.apk` (bertanda tangan). Siapkan catatan rilis untuk GitHub Releases, tapi jangan upload.
- README: cara pasang APK (izinkan instal aplikasi tak dikenal), atribusi, dan pernyataan "alat bantu latihan".

## 10. Urutan kerja

1. Benchmark §3 → catat → lanjut.
2. Skrip data Juz 30 + pangkas audio (§4).
3. Kerangka KMP + mesin audio/model + penyelaras + unit test.
4. Koreksi suara + gating mic + ulangan + petunjuk.
5. UI Murojaah (paling penting), lalu Ringkasan, Pengaturan, Beranda, Onboarding, Tentang.
6. Harness uji + tuning ambang Ragu/Salah dari hasil uji.
7. Build APK debug dan rilis, pasang di A52, lalu tulis `docs/STATUS.md`.

Kalau waktu habis, prioritasnya: **langkah 1–5 untuk layar Murojaah** dulu. Layar lain boleh sederhana asal alurnya jalan.
