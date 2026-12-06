# Laporan M0 · Spike latensi

Tanggal ukur: 2026-12-05. Branch `m0-spike`. Semua angka di bawah berasal dari file hasil ukur di `.cache/results/`
(tidak di-commit; bisa dibuat ulang dengan perintah di bagian "Cara mengulang").

## Ringkasan

| Kriteria M0 | Hasil | Status |
| --- | --- | --- |
| Inferensi per chunk 160 ms ≤ 60 ms di Android kelas menengah | A52, WASM int8, jendela 1,0 s: **p50 326 ms / p95 344 ms** | ❌ meleset ±5,4× |
| Pipeline stabil 10 menit tanpa memory leak | A52 dan desktop: memori datar, tidak ada error | ✅ |
| (desktop, sebagai pembanding) | WebGPU fp16, jendela 1,0 s: audio → logits p50 20 / p95 25 ms | ✅ |
| Suara koreksi: perintah play → sampel keluar | A52 speaker p50 23,2 / p95 25,8 ms · earphone kabel 23,7 / 25,6 ms | ✅ (target ≤ 40 / 80) |
| Kesesuaian jendela geser vs konteks penuh (non-blank) | Tepi 0–80 ms: 4–8% · konteks kanan 320–400 ms: 40–49% | ❌ tidak bisa jadi dasar "ragu"/"salah" |

**Kesimpulan: opsi A (tajweed-v2 dengan jendela geser) tidak lolos M0.**
- Di Samsung A52 biayanya sekitar 5× di atas target, dan WebGPU tidak bisa dipakai di HP ini.
- Terlepas dari kecepatan, output jendela geser terlalu jauh dari output konteks penuh untuk deteksi dini (§3).
- Implementasinya sendiri benar: output identik dengan rujukan Python, dan pengukurnya sudah dicek silang.
- Pipeline audio dan suara koreksi lolos.
- Opsi lanjutan ada di §7. Keputusan ada di tangan pemilik produk.

## Perangkat dan cara ukur

| | Desktop | HP |
| --- | --- | --- |
| Perangkat | Laptop AMD Ryzen 5 5600U (6 core / 12 thread), Radeon Vega iGPU | Samsung Galaxy A52 (SM-A525F), Snapdragon 720G (2× A76 + 6× A55), Adreno 618, RAM 8 GB, Android 14 |
| Browser | Edge 158 (Chromium 158), headless via Playwright. Chrome tidak terpasang di laptop | Chrome 158.0.8127.107 (diperbarui dari 126 pada hari ukur) |
| Akses | `http://localhost:5173` | `adb reverse` + jembatan TCP ke Vite, origin tetap `http://localhost:5173`. Tombol ditekan lewat CDP |
| Isolasi | `crossOriginIsolated = true` | `crossOriginIsolated = true` |

- Model: `Hisnlabs/tajweed-v2` (ADR 0001). Varian: int8 asli (23 MB), fp32 (83 MB), fp16 hasil konversi (41 MB).
- Runtime: onnxruntime-web 1.31.1.
- Jendela tetap 1,0 / 1,28 / 1,6 s, langkah 160 ms. "Total" = mel + inferensi untuk satu langkah.
- Bench memakai 50 langkah berurutan (HP) atau 100 (desktop) pada audio EveryAyah sungguhan, setelah 5 kali warm-up.
- **Verifikasi kebenaran:** setiap konfigurasi men-decode 30 klip dengan konteks penuh, lalu dibandingkan dengan
  `inference.py` HisnLabs (Python, onnxruntime CPU, int8). "28/30" berarti 28 klip identik per simbol.
- Mel (`src/ml/mel.ts`) diuji terhadap faster-whisper: selisih maksimum < 1e-4. Mel streaming (frame di-cache)
  identik bit-per-bit dengan perhitungan per jendela.

## 1. Latensi per ukuran jendela

### Samsung A52 (Chrome 158)

| Konfigurasi | 1,0 s p50 / p95 | 1,28 s | 1,6 s | Cocok dgn Python |
| --- | --- | --- | --- | --- |
| **WASM int8, 1 thread** | **326 / 344 ms** | 407 / 413 | 505 / 512 | 28/30 (PER 0,20%) |
| WASM int8, 2 thread | 257 / 624 | 770 / 784 | 660 / 963 | 28/30 |
| WASM int8, 4 thread | 360 / 548 | 405 / 447 | 498 / 573 | 28/30 |
| WASM fp32, 4 thread | 427 / 464 | 623 / 764 | 664 / 792 | 25/30 (0,50%)* |
| WebGPU fp32 | 334 / 367 | 312 / 338 | 449 / 462 | **0/30 (PER 47,9%)** |
| WebGPU fp16 | — | — | — | **tidak bisa jalan** |

- **WebGPU fp16 tidak didukung di Adreno 618**: GPU ini tidak punya fitur `shader-f16`
  (`Program Cast requires f16 but the device does not support it`).
- **WebGPU fp32 jalan, tetapi output-nya salah** (PER 47,9% terhadap rujukan) dan tidak lebih cepat daripada WASM.
  Dugaan: masalah numerik di driver Adreno. Belum diselidiki lebih lanjut.
- **Thread tambahan tidak membantu di A52**, berbeda dengan desktop (4 thread memberi percepatan 2×). Thread 2 dan 4
  justru lebih lambat atau lebih tidak stabil. Dugaan: thread ke-2 dan seterusnya mendarat di core A55 yang lambat.
  Status termal saat bench: `Thermal Status 0` (tidak di-throttle), AP 40,1 °C, permukaan 35,9 °C.
- Mel streaming di HP: p50 0,5–2,7 ms. Biaya hampir seluruhnya ada di inferensi.

### Desktop (Edge 158)

| Konfigurasi | 1,0 s p50 / p95 | 1,28 s | 1,6 s | Cocok dgn Python |
| --- | --- | --- | --- | --- |
| **WebGPU fp16** | **21,2 / 28,2 ms** | 20,0 / 22,9 | 19,0 / 21,0 | 25/30 (0,60%)* |
| WebGPU fp32 | 21,0 / 24,0 | 19,4 / 21,4 | 22,0 / 24,2 | 25/30 (0,50%)* |
| WASM int8, 4 thread | 61,1 / 63,1 | 74,0 / 77,6 | 91,8 / 95,0 | 28/30 (0,20%) |
| WASM int8, 2 thread | 100,7 / 115,8 | 121,5 / 139,7 | 160,0 / 173,6 | 28/30 |
| WASM int8, 1 thread | 123,3 / 129,2 | 151,8 / 161,9 | 188,8 / 208,5 | 28/30 |
| WASM fp32, 4 thread | 63,2 / 64,2 | 75,2 / 79,1 | 94,3 / 96,7 | 25/30* |

\* Rujukan Python memakai int8, jadi selisih kecil pada fp32/fp16 adalah perbedaan presisi, bukan kesalahan.

- Bench desktop pertama (sebelum offset bench diperbaiki) memberi WASM int8 4 thread 51,8 ms untuk jendela 1,0 s.
  Run ulang di atas memberi 61,1 ms. Variasi antar-run di laptop sekitar 15–20%.
- Di WebGPU, ukuran jendela hampir tidak memengaruhi waktu (GPU belum jenuh).

## 2. Uji stabilitas 10 menit

Sumber audio: 90 detik klip EveryAyah diputar berulang lewat AudioWorklet → ring SharedArrayBuffer → worker,
persis jalur mic kecuali node sumbernya. Memori diukur tiap 10 s dengan `performance.measureUserAgentSpecificMemory()`
(mencakup halaman dan worker).

| | A52 · WASM int8 1 thread · jendela 1,0 s | Desktop · WebGPU fp16 · jendela 1,0 s |
| --- | --- | --- |
| Inferensi p50 / p95 / max | 330 / 348 / 1.307 ms | 16,3 / 20,0 / 371 ms |
| Mel p50 / p95 | 4,1 / 34,2 ms | 1,7 / 3,0 ms |
| **Audio → logits** p50 / p95 | **413 / 492 ms** | **20,1 / 24,9 ms** |
| Langkah dihitung / dibuang | 1.666 / 1.885 (VAD lewati 188) | 3.489 / 1 (VAD lewati 251) |
| Memori sepanjang 10 menit | 69,6–70,4 MB, datar | 109,3–109,9 MB, datar |
| FPS UI saat model berjalan | 60 | — (headless) |

- "Audio → logits" = waktu dari sampel terakhir jendela masuk worklet (timeline AudioContext) sampai logits siap.
  Latensi input hardware (mic → browser) tidak diekspos browser dan **belum termasuk**.
- Di A52, langkah dibuang karena inferensi (330 ms) lebih lama daripada langkah (160 ms). Pipeline tidak macet atau
  menumpuk antrean; ia melompat ke langkah terbaru.
- Dua sampel memori terakhir desktop (1,5 MB) adalah artefak: pengukuran itu selesai setelah worker dihentikan.

## 3. Kesesuaian jendela geser vs konteks penuh (poin 2)

**Cara ukur.** Tiap klip disematkan dalam stream `[1,6 s hening | klip | 0,64 s hening]`. Model dijalankan sekali
dengan konteks penuh (rujukan), lalu dengan jendela tetap yang digeser tiap 160 ms. Setiap frame 20 ms di dalam klip
dibandingkan dengan argmax rujukan, dan dikelompokkan menurut **konteks kanan** yang dimilikinya di jendela itu.
Karena langkahnya 160 ms, setiap frame teramati tepat sekali di tiap kelompok 0–80/80–160 ms, dan seterusnya.

- Data: 275 klip Juz 30 (surat 78 dan 99–114, Qahtani dan Husary). Husary 78:40 dilewati karena lebih dari 30 s.
- Desktop, WASM int8 4 thread. Konteks penuh di jalur ini cocok dengan Python di 256 dari 276 klip.
- Yang diukur adalah **seberapa jauh output jendela geser menyimpang dari output model yang sama dengan konteks
  penuh**, bukan akurasi terhadap bacaan sebenarnya. Rujukan konteks penuh sendiri punya PER sekitar 2,3% (klaim
  HisnLabs).
- "Non-blank sama" = di antara frame yang rujukannya berisi simbol (bukan blank CTC), berapa persen jendela geser
  memberi simbol yang sama. Frame blank tidak dihitung, karena hampir semua frame blank dan akan mengaburkan angka.

| Konteks kanan frame | Jendela 1,0 s | 1,28 s | 1,6 s |
| --- | --- | --- | --- |
| **0–80 ms (tepi, frame terbaru)** | **6,3%** | **4,2%** | **7,9%** |
| 80–160 ms | 14,8% | 12,8% | 18,3% |
| 160–240 ms | 23,6% | 22,1% | 25,9% |
| 240–320 ms | 35,4% | 33,4% | 38,5% |
| **320–400 ms** | **40,4%** | **42,2%** | **48,8%** |
| 400–480 ms | 44,7% | 46,2% | 55,1% |
| 480–560 ms | 44,8% | 52,1% | 60,8% |
| 560–640 ms | 42,2% | 53,4% | 64,3% |
| ≥ 640 ms (konteks kiri makin sedikit) | 27,2% | 41,9% | 55,7% |

PER urutan simbol hasil decode terhadap decode konteks penuh, dengan 9.295 simbol rujukan:

| Cara commit frame | 1,0 s | 1,28 s | 1,6 s |
| --- | --- | --- | --- |
| Saat pertama terlihat (konteks kanan < 160 ms) | 73,6% | 79,3% | 72,1% |
| Setelah punya konteks kanan 320–480 ms | 30,1% | 27,7% | 21,8% |

**Cek silang.** Hitungan yang sama ditulis ulang secara independen di Python (`tools/agreement_check.py`,
onnxruntime CPU, 20 klip, jendela 1,6 s). Hasilnya 5,2% di tepi, 50,4% pada 320–400 ms, dan 55,8% pada ≥ 640 ms,
sama dengan versi browser. Jadi angka ini sifat model, bukan bug pengukur.

**Varian yang dicoba:** menambahkan 0,4 s hening di kanan jendela, meniru klip latih yang diakhiri hening. Tepi
membaik (5,2% → 18,8%; 160–240 ms 28,1% → 49,4%), tetapi plafonnya tetap sekitar 58–63%.

**Arti untuk ambang "ragu" vs "salah":**
- Tidak ada ambang yang bisa dipasang dengan model ini. Di tepi (≤ 80 ms), sekitar 92–96% simbol berbeda dari
  keputusan konteks penuh. Tanda "ragu" yang diambil dari frame tepi hampir selalu akan alarm palsu.
- Bahkan setelah konteks kanan 320–480 ms, sekitar separuh frame non-blank masih berbeda, dan urutan simbolnya
  menyimpang 22–30%. Dengan target false alarm ≤ 5% di M1, tanda "salah" pun tidak bisa diturunkan dari sini.
- Encoder Whisper dengan atensi penuh dua arah ini dilatih dengan satu ayat utuh. Jendela 1–1,6 s terlalu pendek
  baginya, di kedua sisi.

## 4. ConvInteger di onnxruntime-web (poin 3)

- **Didukung.** Model int8 HisnLabs (`ConvInteger` ×2, `MatMulInteger` ×37, `DynamicQuantizeLinear` ×27) jalan di
  backend WASM onnxruntime-web 1.31.1. Output-nya identik dengan Python di 28/30 klip (PER 0,20%). Tidak perlu
  kuantisasi ulang demi kompatibilitas.
- Catatan: onnxruntime-node 1.20 **menolak** `ConvInteger`, sedangkan 1.31 menerimanya. Versi ORT perlu dikunci.
- int8 di WASM hanya sedikit lebih cepat daripada fp32 (desktop 61 vs 63 ms; A52 326 ms untuk 1 thread int8,
  427 ms untuk 4 thread fp32). Kuantisasi QDQ statis belum dicoba.

## 5. WebGPU fp16 (poin 4)

- Desktop: jalan, 19–21 ms. Hampir sama dengan fp32 (19–22 ms) karena iGPU ini tidak jenuh.
- A52: **tidak bisa** (tidak ada `shader-f16`). WebGPU fp32 di A52 salah output. Jalur utama di A52 adalah WASM int8,
  dan jalur itu tidak memenuhi target.
- Konversi fp16 butuh satu perbaikan manual pada node `Cast` (lihat `tools/export_fp16.py`).

## 6. Suara koreksi (AudioBuffer)

Satu rekaman kata (`wbw/078_001_001.mp3`) di-decode sekali menjadi `AudioBuffer`, lalu diputar 20 kali lewat
`AudioBufferSourceNode` pada AudioContext yang sudah berjalan (`latencyHint: 'interactive'`, 48 kHz). "Play → keluar"
= dari pemanggilan `start()` sampai sampel pertama mencapai perangkat output, menurut `getOutputTimestamp()`.

| Perangkat · rute | baseLatency | outputLatency | Play → keluar p50 / p95 | Decode MP3 |
| --- | --- | --- | --- | --- |
| A52 · speaker HP | 4,0 ms | 23 ms | **23,2 / 25,8 ms** | 68,8 ms |
| A52 · earphone kabel 3,5 mm | 4,0 ms | 22 ms | **23,7 / 25,6 ms** | 30,5 ms |
| Laptop · Speakers (Realtek) | 10,7 ms | 44 ms | 49,5 / 54,7 ms | 24,7 ms |
| Laptop · Bluetooth (REDMI Headphones Neo) | 10,0 ms | 312 ms | 318,7 / 321,6 ms | 22,0 ms |

- Rute earphone diverifikasi dari log audio Android (`headset(4)` tersambung sebelum uji).
- Hasil earphone pertama dibuang karena diambil saat bench dan dua stream berjalan bersamaan (p95 303 ms). File-nya
  diberi label `TERCEMAR`.
- **Bluetooth menambah sekitar 270 ms.** Deteksi rute Bluetooth (dari `outputLatency`) dan peringatan ke pengguna
  wajib ada, sesuai brief.
- **Temuan penting untuk M1: file audio per kata diawali hening.** Dari 9 file, suara (−30 dB dari puncak) baru mulai
  27–230 ms setelah awal file, median sekitar 125 ms. Tanpa pemangkasan, latensi yang *didengar* bertambah sebesar
  itu. Solusinya: titik mulai per kata dihitung saat data disiapkan, lalu diputar dengan `start(when, offset)`.
- Belum diukur: loopback akustik speaker → mic (latensi nyata dan apakah koreksi terbaca sebagai bacaan). Itu masuk
  harness M1.

## 7. Opsi setelah M0

Opsi A gagal karena dua hal yang saling lepas:
1. **Latensi di Android:** 326 ms per langkah di A52, sedangkan targetnya 60 ms. WebGPU tidak tersedia secara layak
   di HP ini.
2. **Kualitas streaming:** bahkan di desktop yang cepat, output jendela geser terlalu jauh dari output konteks penuh
   untuk deteksi dini (§3).

Memperkecil jendela memang menurunkan biaya, tetapi memperburuk poin 2. Memperbesar langkah melanggar target
latensi. Jadi tidak ada setelan A yang lolos.

| Opsi | Isi | Biaya | Risiko |
| --- | --- | --- | --- |
| **D · model streaming sendiri** (rekomendasi) | Model CTC kecil yang cache-aware (Conformer atau Zipformer kausal dengan chunk 160 ms + cache konteks kiri), keluaran Quran phonetic script yang sama. Label dari phonetizer `quran-transcript` (MIT) atas teks ayat, dan/atau distilasi dari tajweed-v2 (Apache-2.0 mengizinkan) | Butuh GPU untuk melatih (cloud), data audio berlisensi jelas, dan waktu berhari-hari | Akurasi model kecil belum diketahui. Lisensi data audio latih perlu dicek (EveryAyah, RetaSy, muaalem-annotated) |
| **D0 · uji arsitektur dulu** (langkah pertama D) | Ekspor beberapa arsitektur kandidat dengan **bobot acak** ke ONNX int8, lalu ukur per chunk 160 ms di A52. Latensi tidak bergantung pada bobot, jadi ukuran model yang muat dalam 60 ms ketahuan **sebelum** melatih apa pun | Sekitar 1 hari, tanpa GPU | Rendah |
| **E · WebNN** | Coba model yang sama lewat execution provider WebNN (yang di Android memakai akselerator perangkat) | Setengah hari | Ketersediaan WebNN di Chrome Android 158 belum saya cek. Kualitas streaming (poin 2) tidak terselesaikan |
| A' · mode turun | Pakai A apa adanya di perangkat lemah dengan langkah besar | — | Tidak disarankan: latensi lebih dari 0,5 s dan kualitas buruk |

**Usulan urutan:** D0 dulu, dengan E dicek sambil jalan karena murah. Hasil D0 menentukan ukuran model yang
mungkin, lalu kita putuskan anggaran GPU dan data untuk melatih D. Penyelaras M1 (phonetizer, alignment, koreksi
suara) bisa dikembangkan paralel di desktop memakai tajweed-v2 konteks penuh sebagai pengganti sementara, karena
antarmuka `AcousticModel` sudah memisahkan keduanya. Target latensi M1 baru bisa dinilai setelah model D ada.

Temuan lain yang terbawa ke M1:
- Audio per kata perlu dipangkas heningnya (titik mulai per kata, §6).
- Peringatan Bluetooth berdasarkan `outputLatency`.
- Versi onnxruntime-web perlu dikunci (perilaku `ConvInteger` berbeda antarversi).
- Thread WASM tidak bisa diandalkan di SoC dengan sedikit core besar. Ukur per perangkat saat first run, sesuai
  brief.

## Yang belum diukur atau dikerjakan di M0

- Latensi input hardware (mic → browser): browser tidak mengeksposnya. Angka "audio → logits" di atas tidak
  mencakupnya.
- Loopback akustik speaker → mic, dan perbandingan akurasi `echoCancellation` on/off (masuk harness M1).
- Uji live dengan mic sungguhan di HP. Jalur mic sama dengan uji file kecuali node sumbernya, dan sudah ada di
  halaman spike (tombol "Mulai mic").
- Safari iOS (tidak ada perangkat).
- Kuantisasi statis QDQ dan WebGPU di HP lain yang punya `shader-f16`.
- Fallback `postMessage` (tanpa `crossOriginIsolated`) sudah ditulis, tetapi belum diukur.

## Cara mengulang

```sh
npm install
npm run fetch:model                                   # model tajweed-v2 ke public/models/
tools/.venv/Scripts/python tools/export_fp16.py       # model fp16
npm run fetch:bench                                   # klip EveryAyah + rujukan Python + fixture mel
npm test
npm run dev
node tools/run-desktop.mjs bench "runs=100&configs=webgpu-fp16,wasm-int8-4"
node tools/run-desktop.mjs soak "config=webgpu-fp16&window=1&minutes=10"
node tools/run-desktop.mjs agreement "agreeConfig=wasm-int8-4"            # tambah "&from=161" untuk melanjutkan
node tools/merge-agreement.mjs out.json part1.json part2.json              # gabungkan bagian
PYTHONIOENCODING=utf-8 tools/.venv/Scripts/python tools/agreement_check.py 20   # cek silang di Python
node tools/run-desktop.mjs audioOut
# HP (USB debugging aktif):
node tools/adb-bridge.mjs &            # Vite di Windows hanya listen di ::1
adb reverse tcp:5173 tcp:5174
adb forward tcp:9222 localabstract:chrome_devtools_remote
node tools/peek-android.mjs "http://localhost:5173/?device=a52&debug=1&auto=bench&runs=50&configs=wasm-int8-1"
node tools/android-click.mjs "#route=speaker" "#audioOut"
```

## Native Note 9 (M1, 2026-12-05)

HP uji acuan diganti ke **Samsung Galaxy Note 9 (SM-N960F, Exynos 9810: 4× Mongoose M3 2,7 GHz + 4× Cortex-A55
1,8 GHz, Android 10)** atas keputusan pemilik produk. Angka di bagian ini **tidak** dibandingkan dengan angka A52 di atas.

- APK debug native (Kotlin, ONNX Runtime Android **1.32.0**, CPU EP). Versi 1.20.0 menolak model ini
  (`ConvInteger(10)` tidak diimplementasikan), jadi versi ORT dikunci.
- Model: `streaming/fastconformer_quran_streaming_int8.onnx` (sha256 `3f355d10…`). Frontend mel Kotlin identik dengan
  rujukan Python `tools/stream_ref.py` (selisih maks < 2·10⁻³, `FrontendTest`).
- Audio: 12 klip Qahtani 78:1–12 (67,2 s) dari file, didorong per tik. "Tik" = waktu frontend + inferensi untuk satu
  tik audio. 320 ms = dua langkah 160 ms (graph tidak punya mode 320, ADR 0003). Status termal 0 sepanjang uji.
- Syarat lolos §3: p50 tik ≤ 60% durasi tik.

| Model · EP | Thread | 160 ms (p50 / p95) | 320 ms | 560 ms | Status |
| --- | --- | --- | --- | --- | --- |
| int8 · CPU | 1 | 455 / 489 ms (284%) | 1.033 / 1.252 (323%) | 762 / 928 (136%) | ❌ |
| int8 · CPU | 2 | 348 / 470 (217%) | 762 / 1.103 (238%) | 547 / 855 (98%) | ❌ |
| int8 · CPU | 4 | 727 / 1.113 (454%) | — | — | ❌ (dihentikan) |
| fp32 · XNNPACK | 1 | 772 / 939 (483%) | — | 1.053 / 1.348 (188%) | ❌ |

Pembanding desktop (Ryzen 5 5600U, Python onnxruntime 1.32 CPU, 4 thread): 160 ms → 51 ms, 560 ms → 84 ms.

**Pengamatan**
- Biaya per langkah hampir tetap: 560 ms (7 frame keluaran) hanya 1,7× lebih mahal daripada 160 ms (2 frame).
  Dugaan: tiap langkah memproyeksikan ulang 70 frame konteks kiri (cache) di 17 layer, sehingga ada sekitar
  300 ms biaya tetap per panggilan di 1 thread.
- 4 thread lebih lambat daripada 2. Dugaan: thread ORT jatuh ke core A55. Pemakuan thread ke core besar
  (`session.intra_op_thread_affinities`) sudah ditulis, tetapi **belum terukur**, karena HP kehilangan otorisasi
  adb di tengah uji.
- Core Mongoose M3 kemungkinan tidak punya instruksi dot-product int8 (`sdot`, ARMv8.2), sedangkan A76 di A52
  punya. Ini belum diverifikasi dari `/proc/cpuinfo`.
- Teks hasil decode di HP sedikit berbeda dari Python (beberapa harakat hilang, misalnya "العظيمِ" vs "الْعَظِيمِ"),
  padahal mel-nya identik. Dugaan: kernel int8 ARM ORT berbeda secara numerik. Dampaknya ke akurasi belum diukur.

**Kesimpulan sementara: semua ukuran chunk gagal di Note 9 dengan model E.** Sesuai §3, pekerjaan berhenti di sini
untuk keputusan pemilik produk. Mic live, latensi mic→token, memori, dan latensi pemutar koreksi native belum
diukur (bench mic/player sudah ada di `BenchActivity`).

### Lanjutan (2026-12-06): diagnosis dan model kuantisasi ulang

- Dugaan "memproses ulang 70 frame cache" di atas **keliru**. Cache streaming bekerja dengan benar
  (`cache_last_channel_len` naik 2→4→…→70). Biaya tetap per langkah berasal dari **`ConvInteger`**, yang memakan
  58% waktu karena kernelnya tidak dioptimasi di ORT CPU.
- Note 9 memang tidak punya `asimddp` (dot-product int8).
- Model fp32 resmi dikuantisasi ulang hanya untuk MatMul (`tools/requantize.py`, ADR 0005). Akurasinya sama
  dengan int8 asli (token error 23,8% di 30 klip desktop).

| Note 9, int8 MatMul saja, 4 thread | 160 ms | 320 ms | 560 ms |
| --- | --- | --- | --- |
| p50 per tik (bench file, HP dingin) | 104 ms (65%) ❌ | 210 ms (66%) ❌ | **129 ms (23%) ✅** |

- Pemakuan thread ke core besar tidak mengubah hasil (105 / 211 ms).
- **Keputusan:** chunk 560 ms (aturan pemilik produk: hanya 560 ms yang lolos, lanjut §10).
- Di aplikasi (layar Murojaah, mic live, UI berjalan, HP hangat setelah ±2 jam uji, core besar di 1,26 GHz):
  inferensi p50 250–270 ms, p95 ±340 ms, capture→keputusan p50 ±270 ms. Ini masih real-time (±48% dari 560 ms).
- Pemutar koreksi: play → sampel pertama keluar p50 16,8 ms, p95 23,6 ms. Decode Opus pertama ±100 ms per kata,
  jadi suara di-preload di thread latar saat sesi mulai.
- Memori (PSS): ±52 MB saat start, 65–85 MB di akhir bench mic.
- Battery Saver atau layar terkunci membuat inferensi 8–25× lebih lambat (aplikasi dipindah ke core kecil).
