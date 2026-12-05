# BRIEF.md — Lisan (untuk Claude Code)

> Ini brief lengkap. Desain ada di `design/` (mulai dari `design/HANDOFF.md`). Kredensial ada di `.env` (lihat `.env.example`).

### Peran dan tujuan

Kamu adalah senior engineer yang ahli di Web Audio, inferensi ML di browser (ONNX Runtime Web / WebGPU / WASM), dan pengenalan suara Arab/Al-Qur'an.

Bangun **PWA murojaah Al-Qur'an** yang menyimak bacaan hafalan pengguna dan **mengoreksi kesalahan seketika, seperti disimak guru sungguhan**. Pengguna membaca dari hafalan, ayat tersembunyi. Setiap kata yang benar langsung "terbuka" di layar. Kata atau harakat yang salah langsung ditandai, tanpa jeda yang terasa.

**Fitur pembeda utama: koreksi dengan SUARA.** Begitu pengguna salah, aplikasi langsung memperdengarkan bacaan yang benar, seperti guru yang menyimak setoran lalu menyela dengan lafaz yang betul. Aplikasi lain (Tarteel, dll.) hanya menandai dengan tulisan, dan itu pun terlambat. Fitur ini prioritas setara dengan deteksi kesalahan, bukan tambahan.

**Prioritas nomor satu adalah latensi.** Semua keputusan arsitektur harus tunduk pada target ini:

| Metrik | Target p50 | Batas p95 |
| --- | --- | --- |
| Akhir kata diucapkan → kata benar terbuka di layar | ≤ 150 ms | ≤ 250 ms |
| Awal penyimpangan (fonem salah mulai diucapkan) → tanda kesalahan muncul | ≤ 200 ms | ≤ 300 ms |
| Kesalahan terkonfirmasi → suara bacaan benar mulai terdengar | ≤ 40 ms | ≤ 80 ms |
| Awal penyimpangan → suara bacaan benar mulai terdengar (end-to-end) | ≤ 300 ms | ≤ 400 ms |
| Frame UI saat model berjalan | 60 fps, tidak ada jank | — |

Sebagai pembanding, guru manusia biasanya bereaksi sekitar 250–400 ms. Kita harus **lebih cepat dari manusia**, sambil tetap terasa santun dan tidak "galak".

---

### Desain UI

- Desain dari Bagian 1 sudah diekspor ke `design/`: PNG per layar, `tokens.css`/`tokens.json`, aset SVG, dan `HANDOFF.md` (catatan interaksi). Baca `HANDOFF.md` lebih dulu. Kalau FigCraft MCP tersedia di sesi ini, kamu boleh membaca file `.figcraft` langsung untuk ukuran dan jarak yang presisi. **Pakai komponen, token warna, tipografi, dan layout dari ekspor itu. Jangan mendesain ulang.**
- Kalau ada layar atau state yang belum ada di desain (misal: state "ragu", loading model, izin mikrofon ditolak), buat yang konsisten dengan desain yang ada dan catat di `DESIGN_GAPS.md`.

#### Format mushaf: Mushaf Madinah, rasm Utsmani, Hafs 'an 'Ashim (wajib)

- Tampilan harus **identik dengan Mushaf Madinah cetakan Kompleks Raja Fahd (KFGQPC)**: 604 halaman, 15 baris, pemenggalan baris dan halaman persis sama, kepala surat berornamen, basmalah, tanda akhir ayat ۝ bernomor Arab-Indik, tanda waqaf, sajdah ۩, dan rub' hizb ۞.
- **Render memakai font glyph QCF V2 per halaman** (`p1`…`p604`, satu font per halaman mushaf) dengan field `code_v2` + `page_number` + `line_number` per kata dari Quran.com / Quran Foundation API (mushaf id 1 = QCF V2, Madinah, 604 halaman). Jangan merender dengan font Unicode biasa lalu membiarkan browser memenggal baris sendiri.
- **Unduh semua data dan font saat build atau first run**, lalu simpan lokal (IndexedDB + Cache Storage). Data per kata minimal: `id`, `verse_key`, `position`, `page_number`, `line_number`, `char_type_name` (word/end), `code_v2`, `text_uthmani`. Font 604 halaman di-lazy-load per halaman dan di-prefetch ±2 halaman. Saat murojaah tidak boleh ada request jaringan.
- **Pisahkan teks tampilan dan teks untuk model.** `code_v2` hanya untuk render. `text_uthmani` dipakai phonetizer/penyelaras. Keduanya dihubungkan lewat word id yang sama, jadi event dari penyelaras langsung menunjuk ke `<span>` kata di halaman.
- **Arah RTL lewat platform, bukan dengan membalik data.** Kontainer halaman dan tiap baris memakai `dir="rtl"` (flex/justify bawaan). Array kata tetap dalam urutan baca (kata pertama = index 0) dan **tidak boleh di-reverse**. Kata pertama tiap baris harus muncul di tepi kanan. Tambahkan test visual/DOM yang memastikan ini.
- Setiap kata adalah elemen sendiri (`<span data-word-id>`), sehingga status (tersembunyi, ragu, salah, dll.) bisa diterapkan per kata tanpa merusak justifikasi baris. Kata tersembunyi tetap memakan lebar yang sama (glyph dirender transparan + bar placeholder), supaya layout halaman tidak bergeser saat kata terbuka.
- Font QCF menggambar satu kata sebagai satu glyph, jadi harakat tidak bisa diwarnai satu per satu. Kesalahan harakat ditandai di level kata, dan rinciannya ditampilkan di chip.
- Cek dan patuhi syarat lisensi/atribusi data dan font (Quran Foundation API butuh client id/token. Kalau memakai dump data terbuka, catat sumbernya di `docs/ADR/`).

---

### Arsitektur wajib (low-latency, on-device)

Semua pemrosesan suara terjadi **di perangkat**. Tidak ada round-trip server di jalur kritis.

```
Mic → AudioWorklet → SharedArrayBuffer ring buffer → Audio/ML Worker
    → model akustik streaming (fonem CTC) → penyelaras online (WASM)
    → event kesalahan → main thread → UI mushaf
```

#### 1. Capture audio
- `getUserMedia` dengan `{ echoCancellation: true, noiseSuppression: true, autoGainControl: true, channelCount: 1 }`. Echo cancellation wajib aktif karena aplikasi memutar suara koreksi lewat speaker. Bandingkan akurasinya dengan `echoCancellation: false` + headset, lalu laporkan.
- `AudioContext({ latencyHint: 'interactive' })`. Resample ke 16 kHz mono **di dalam AudioWorklet**.
- Kirim audio dari worklet ke worker lewat **SharedArrayBuffer ring buffer + Atomics**, bukan `postMessage` per blok.
- Butuh `crossOriginIsolated`: set header `Cross-Origin-Opener-Policy: same-origin` dan `Cross-Origin-Embedder-Policy: require-corp` di dev server dan di konfigurasi hosting. Sediakan fallback `postMessage` kalau tidak tersedia.
- VAD ringan (energi + zero-crossing, atau Silero VAD ONNX kalau masih masuk anggaran latensi) untuk melewati hening.

#### 2. Model akustik streaming
- Output yang dibutuhkan: **probabilitas fonem per frame (~20 ms) dengan CTC**, termasuk harakat (fathah, kasrah, dhammah, sukun, tanwin, mad).
- **Jangan pakai Whisper atau model encoder-decoder** di jalur realtime. Model itu memproses potongan audio utuh dan tidak cocok untuk streaming per frame.
- Pakai inferensi **chunked streaming**: chunk 160 ms + lookahead ≤ 80 ms + left-context cache. Model tetap resident di memori, dan lakukan warm-up saat aplikasi dibuka.
- Runtime: ONNX Runtime Web, **WebGPU sebagai jalur utama, WASM SIMD + threads sebagai cadangan**. Model kuantisasi int8, target ≤ 30 MB.
- Kandidat model yang perlu kamu evaluasi (cek ketersediaan, lisensi, ukuran, dan kemampuan streaming sebelum memilih):
  - `HisnLabs/tajweed-v2` di Hugging Face (ONNX int8 ~23 MB, Apache-2.0, fonetik + tajwid)
  - Model Muaalem dari obadx (CTC multi-level, Quran Phonetic Script; paper arXiv 2509.00094)
  - `Muno459/fastconformer-quran` (FastConformer, cocok untuk streaming; cek lisensi dan cara ekspor ke ONNX)
- Buat **lapisan abstraksi `AcousticModel`** supaya model bisa diganti tanpa mengubah penyelaras atau UI. Tulis skrip ekspor/kuantisasi ONNX di `tools/`.

#### 3. Penyelaras online (inti kecepatan)
Teks yang seharusnya dibaca **sudah diketahui**. Jadi ini bukan pengenalan suara bebas, melainkan **verifikasi terhadap teks yang diharapkan**. Ini yang membuatnya cepat dan akurat.

- Tulis di **Rust → WebAssembly** (atau TypeScript yang sangat teroptimasi kalau WASM tidak sepadan). Penyelaras harus jalan di bawah 5 ms per chunk.
- Ubah teks Utsmani per kata menjadi urutan fonem (phonetizer berbasis aturan riwayat Hafs: mad, idgham, iqlab, ikhfa, waqaf di akhir ayat, hamzah wasl). Cek apakah proyek Muaalem/obadx sudah menyediakan phonetizer yang bisa dipakai. Kalau ada, pakai itu.
- **Online CTC alignment dengan beam kecil** terhadap jendela fonem yang diharapkan (posisi saat ini + ~3 kata ke depan). Izinkan jalur substitusi, deletion (kata terlewat), dan insertion (kata berlebih).
- **Deteksi dini di tengah kata.** Jangan tunggu kata selesai. Begitu skor jalur "fonem yang diharapkan" turun di bawah ambang selama ≥ 2–3 frame berturut-turut sementara fonem lain dominan, langsung keluarkan event kesalahan.
- **Konfirmasi kata benar** begitu fonem terakhir kata itu teralign dengan keyakinan cukup. Jangan tunggu jeda atau akhir ayat.
- **Deteksi lompat / mutasyabihat.** Kalau skor terhadap jendela yang diharapkan rendah selama > ~600 ms, jalankan pencari posisi (indeks n-gram fonem seluruh mushaf, atau minimal ruang lingkup sesi). Tandai sebagai "pindah ayat" dan sebutkan ayat yang dibaca. Untuk pasangan ayat mutasyabihat, beri pesan khusus.
- **Mengulang beberapa kata sebelumnya (waqaf lalu ibtida').** Penghafal sering berhenti untuk ambil napas atau mengingat lanjutan ayat, lalu mengulang dari beberapa kata sebelumnya. Ini **bukan kesalahan**, dan dalam tajwid memang lazim (waqaf, lalu ibtida' dari tempat yang pantas).
  - Satuan jendela ulangan adalah **kata**, bukan huruf, karena orang mengulang mulai dari awal kata. Titik mundur yang diterima sebagai ulangan:
    1. **Sampai 7 kata ke belakang** dari posisi terjauh. Ini kasus paling umum, biasanya 2–5 kata.
    2. **Awal ayat saat ini**, berapa pun panjang ayatnya (titik ibtida' yang wajar).
    3. **Awal ayat sebelumnya**, hanya kalau ayat itu pendek (≤ 7 kata, umum di Juz 30).
  - Mundur lebih jauh dari itu juga **tidak dianggap salah**. Pencari posisi menangani itu sebagai pindah posisi: penanda posisi baca melompat, lalu lanjut menyimak.
  - Kalau kata yang terdengar cocok dengan kata **di depan** sekaligus **di belakang** (frasa berulang seperti كَلَّا سَيَعۡلَمُونَ di An-Naba' 4–5), utamakan tafsiran "lanjut ke depan". Pindah ke tafsiran "ulangan" hanya kalau 2 kata berikutnya mengonfirmasinya.
  - Jendela pencocokan tetap mencakup ~3 kata ke depan.
  - Lompatan mundur ke dalam jendela itu dianggap **ulangan**: keluarkan event `repeat_started`, jangan `word_inserted`, jangan memutar koreksi suara, jangan mengurangi skor. Kata yang sudah terbuka tetap terbuka. Penanda posisi baca di UI ikut mundur.
  - Bagian yang diulang **tetap dinilai**. Kalau kata yang diulang dibaca salah, tandai sebagai kesalahan biasa. Kalau ulangan membenarkan kata yang tadi salah, catat sebagai `self_corrected`.
  - Begitu ulangan melewati titik terjauh yang pernah dicapai, keluarkan `repeat_ended` dan lanjut normal.
  - Bedakan dari lompat jauh/mutasyabihat: mundur lebih jauh dari jendela, atau ke ayat lain di luar jendela, ditangani pencari posisi.
  - Hening sebelum mengulang (napas 1–3 detik) **tidak boleh** memicu petunjuk terlalu cepat. Petunjuk tingkat 1 baru muncul kalau hening > 3 detik **dan** pengguna belum mulai mengulang.
  - Opsional untuk mode Ketat (fase akhir): catatan halus kalau ibtida' dimulai dari tempat yang janggal (mis. memulai dari kata yang memutus idhafah). Hanya informasi, bukan kesalahan.
  - Statistik sesi mencatat jumlah ulangan terpisah dari kesalahan. Ulangan bukan hal buruk.
- **Pencari posisi awal.** Pengguna boleh mulai dari ayat mana saja dalam rentang yang dipilih. Tentukan posisi dari ~1,5–2 detik audio pertama.

#### 4. Perilaku "seperti disimak guru"
Guru yang baik itu cepat tapi tidak asal potong. Implementasikan:

- **Dua tingkat tanda.**
  - *Ragu* (kuning, halus): muncul seketika saat penyimpangan baru terdeteksi.
  - *Salah* (merah): dikonfirmasi saat keyakinan melewati ambang kedua atau kata berakhir.
  Tanda kuning harus bisa hilang sendiri kalau ternyata bacaannya benar.
- **Jendela koreksi diri.** Kalau pengguna mengulang dan membenarkan sendiri dalam ~1,5 detik, catat sebagai "dikoreksi sendiri" (bukan kesalahan penuh). Tanda berubah jadi status yang berbeda.
- **Umpan balik non-visual opsional** (bisa diatur pengguna): getar singkat `navigator.vibrate(30)` dan/atau nada lembut pendek saat salah, seperti guru mengetuk meja. Diputar lewat AudioContext yang sudah aktif supaya tanpa delay. Hati-hati, jangan sampai nada ini masuk lagi ke mic dan dibaca model.
- **Bantuan saat macet.** Hening > 3 detik di tengah ayat → petunjuk bertahap: (1) huruf awal, (2) kata berikutnya penuh, (3) sisa ayat. Pemakaian petunjuk dicatat. Huruf awal (tingkat 1) tidak bisa diambil dari glyph QCF, karena satu kata = satu glyph. Tampilkan huruf awal itu sebagai overlay di slot kata dengan font Unicode KFGQPC Uthmanic Script Hafs (dari `text_uthmani`). Tingkat 2 dan 3 membuka glyph QCF aslinya.
- **Janji privasi di onboarding** ("Suara tidak dikirim ke mana pun") hanya boleh tampil selama semua pengenalan suara berjalan di perangkat. **Jangan menambahkan fallback ke server** tanpa persetujuan saya. Kalau suatu saat ada, teks onboarding wajib diubah dan fallback itu harus opt-in.
- **Ambang yang bisa diatur**: mode "Ketat" (harakat ikut dinilai) dan "Lancar" (hanya kata).

#### 4b. Koreksi suara seperti guru (fitur inti)

**Sumber suara: rekaman bacaan manusia per kata, BUKAN TTS.** Lafaz Al-Qur'an tidak boleh disintesis mesin.
- Pakai audio word-by-word dari Quran.com / Quran Foundation (field `audio_url` per kata, mis. `wbw/078_003_001.mp3`). Cek lisensi dan qari-nya.
- Siapkan juga opsi audio per ayat dari qari murattal (mis. EveryAyah) + data timing per kata (segments). Dengan itu, koreksi bisa memutar potongan "dari kata yang salah sampai akhir frasa".
- Audio diunduh per juz bersama data mushaf dan disimpan di Cache Storage/OPFS. **Saat murojaah tidak boleh ada request jaringan.**

**Rahasia latensi rendah:**
- Saat halaman dibuka, **decode lebih dulu** semua audio kata di halaman itu dan halaman berikutnya menjadi `AudioBuffer` di memori. Satu halaman ±100–150 kata, kecil.
- Putar dengan `AudioBufferSourceNode` pada `AudioContext` yang **sama dan sudah berjalan** (dibuat saat tombol mic ditekan, supaya lolos autoplay policy). Jangan memakai `<audio>`/`HTMLAudioElement`, karena delay-nya puluhan sampai ratusan ms.
- Ukur dan tampilkan `AudioContext.outputLatency` / `baseLatency` di overlay debug. Bluetooth earbuds bisa menambah 150–250 ms. Deteksi dan beri tahu pengguna, sarankan earphone kabel atau speaker HP.

**Perilaku (bisa diatur di Pengaturan, default "Langsung"):**
- **Langsung** (seperti guru yang menyela): begitu kesalahan **terkonfirmasi** (tingkat merah, bukan kuning), putar lafaz kata yang benar. Untuk kata terlewat, putar kata yang terlewat. Untuk lompat ayat/mutasyabihat, putar 2–3 kata awal dari posisi yang seharusnya.
- **Di akhir ayat**: kumpulkan kesalahan, lalu putar koreksinya saat pengguna berhenti di akhir ayat.
- **Mati**: hanya tanda visual.
- Petunjuk saat macet tingkat 2 juga memutar suara kata berikutnya.
- **Jangan pernah bersuara untuk tanda "ragu".** Koreksi suara yang keliru jauh lebih mengganggu daripada tanda visual yang keliru, jadi ambang keyakinannya lebih tinggi.

**Setelah koreksi diputar:**
- Penyelaras masuk mode "menunggu ulangan": mengharapkan pengguna mengulang dari kata yang dikoreksi (atau dari awal ayat). Ulangan yang benar dicatat sebagai "dikoreksi setelah disimak", bukan kesalahan baru.
- Kalau pengguna terus membaca tanpa mengulang, jangan memutar koreksi berulang-ulang. Tandai saja, lalu lanjut.

**Mencegah aplikasi "mendengar dirinya sendiri":**
- Selama koreksi diputar + 150 ms ekor, frame mic **tidak diumpankan ke penyelaras** (gating berdasarkan jadwal playback di timeline AudioContext yang sama). Model tetap jalan supaya state streaming tidak putus.
- Andalkan echo cancellation browser sebagai lapisan kedua. Uji di speaker HP tanpa headset.
- Kalau pengguna terus membaca sambil koreksi diputar (bertabrakan), hentikan koreksi dengan fade-out 30 ms dan kembali menyimak.

#### 5. Jenis kesalahan (event dari penyelaras)
```ts
type RecitationEvent =
  | { type: 'word_confirmed'; wordId: string; t: number }
  | { type: 'word_suspect';   wordId: string; t: number; score: number }
  | { type: 'word_error';     wordId: string; t: number; kind: 'substitution'|'harakat'|'letter'; heard?: string }
  | { type: 'word_skipped';   wordId: string; t: number }
  | { type: 'word_inserted';  afterWordId: string; t: number; heard?: string }
  | { type: 'self_corrected'; wordId: string; t: number }
  | { type: 'position_jump';  from: string; to: string; t: number; mutasyabihat?: boolean }
  | { type: 'stall';          wordId: string; t: number; level: 1|2|3 }
  | { type: 'correction_played'; wordId: string; t: number; audioStartT: number }
  | { type: 'repeated_after_correction'; wordId: string; t: number }
  | { type: 'repeat_started'; fromWordId: string; toWordId: string; t: number }
  | { type: 'repeat_ended';   wordId: string; t: number };
```
`t` = timestamp audio (dari sample counter), bukan `Date.now()`, supaya latensi bisa diukur akurat.

#### 6. Rendering UI
- Main thread hanya menerima event, lalu mengubah state kata. **Tidak ada inferensi atau penyelarasan di main thread.**
- Update DOM per kata dengan class CSS (tanpa re-render seluruh halaman). Pakai `requestAnimationFrame` untuk batch update. Transisi buka kata ≤ 80 ms.
- Penanda posisi baca (kata yang sedang dibaca) terpisah dari state kata dan bisa mundur saat ulangan.
- State per kata: `hidden | revealed | suspect | error | skipped | self_corrected | hinted | correcting | corrected_after_listen` (correcting = sedang diperdengarkan: kata menyala + ikon speaker kecil, mic tampil "dijeda sebentar").

---

### Fitur produk (setelah mesin realtime lolos target)

1. Pilih rentang: surat, juz, halaman, atau "jadwal hari ini".
2. Mode murojaah (ayat tersembunyi) dan mode membaca (ayat terlihat, hanya koreksi).
3. Ringkasan sesi: daftar kesalahan, putar ulang audio tepat di kata yang salah (simpan buffer audio sesi secara lokal), dan skor kelancaran.
4. Jadwal murojaah spaced repetition per halaman, berbobot riwayat kesalahan.
5. Peta kelemahan per halaman mushaf.
6. Offline penuh: Service Worker meng-cache app shell, data mushaf, font, dan model. Model diunduh sekali dengan progress bar dan bisa dilanjutkan kalau terputus. Simpan di Cache Storage atau OPFS.
7. Data lokal di IndexedDB (Dexie). Sinkron akun bersifat opsional dan **di luar jalur realtime**.
8. Privasi: audio tidak pernah keluar dari perangkat tanpa izin eksplisit.

---

### Instrumentasi latensi (wajib dari hari pertama)

- Buat **overlay debug** (aktif lewat `?debug=1`) yang menampilkan secara live: latensi audio→event, waktu inferensi per chunk, waktu penyelaras, backend aktif (WebGPU/WASM), dan p50/p95 bergulir.
- Harness juga mengukur **latensi koreksi suara**: dari timestamp awal kesalahan di file uji sampai sampel pertama audio koreksi keluar (pakai `AudioContext.getOutputTimestamp()`). Uji juga loopback speaker→mic untuk memastikan koreksi tidak terbaca sebagai bacaan pengguna.
- Buat **harness benchmark** `npm run bench:latency`. Harness ini memutar file audio murottal berlabel (misal dari EveryAyah, dengan kesalahan sintetis yang disisipkan: kata dihapus, harakat ditukar, ayat dilompati, **mengulang 2–6 kata sebelumnya setelah jeda napas**), lalu melaporkan latensi dan akurasi deteksi (precision/recall per jenis kesalahan, tingkat false alarm).
- **Benchmark perangkat saat first run.** Kalau perangkat tidak sanggup memenuhi target, turunkan otomatis (model lebih kecil, chunk lebih besar) dan beri tahu pengguna dengan jujur.

---

### Urutan kerja dan kriteria selesai

Kerjakan per milestone. **Di akhir tiap milestone, berhenti, tunjukkan hasil ukur, dan tunggu konfirmasi saya** sebelum lanjut.

**M0 — Spike latensi (paling penting).**
Halaman minimal: mic → worklet → worker → model → log probabilitas fonem. Ukur latensi end-to-end di desktop dan HP Android kelas menengah (Chrome).
*Selesai jika:* inferensi per chunk 160 ms ≤ 60 ms di HP Android kelas menengah, dan pipeline jalan stabil 10 menit tanpa memory leak.
Sertakan laporan pemilihan model (tabel: model, ukuran, lisensi, streaming atau tidak, latensi terukur, PER jika diketahui).

**M1 — Penyelaras + Juz 30.**
Phonetizer, online alignment, deteksi kata salah/terlewat/berlebih, konfirmasi kata, dan **koreksi suara mode "Langsung"** (audio per kata Juz 30 di-cache dan di-predecode). Juz 30 saja.
*Selesai jika:* target latensi di tabel atas tercapai di `bench:latency` (termasuk latensi koreksi suara), recall kata salah ≥ 90%, false alarm ≤ 5% pada bacaan yang benar (termasuk bacaan benar yang berisi ulangan), ulangan tidak pernah memicu koreksi suara, dan uji speaker HP tanpa headset tidak menghasilkan deteksi palsu dari suara koreksi.

**M2 — Harakat, mode guru, UI dari desain.**
Deteksi harakat (koreksi suaranya memutar kata yang benar), mode koreksi "Di akhir ayat" dan "Mati", mode menunggu ulangan, dua tingkat tanda, jendela koreksi diri, petunjuk saat macet, umpan balik getar/nada, dan integrasi penuh dengan desain yang diekspor.

**M3 — 30 juz, pencari posisi, mutasyabihat, offline penuh.**

**M4 — Ringkasan sesi, spaced repetition, peta kelemahan.**

---

### Aturan teknis

- Stack: Vite + TypeScript strict. Framework UI mengikuti hasil ekspor desain. Worker memakai Comlink atau message protocol bertipe. Penyelaras di Rust (`wasm-pack`).
- Uji di Chrome Android, Safari iOS (perhatikan dukungan WebGPU dan batas memori; jalur WASM harus tetap memenuhi target semampunya), dan desktop.
- Tulis unit test untuk phonetizer (contoh-contoh aturan tajwid Hafs) dan penyelaras (kasus substitusi, deletion, insertion, lompat ayat).
- Jangan mengarang angka. Semua klaim latensi dan akurasi harus berasal dari hasil ukur.
- Kalau sebuah model atau library ternyata tidak tersedia, lisensinya tidak cocok, atau tidak bisa streaming, **laporkan dan usulkan alternatif**. Jangan diam-diam mengganti pendekatan.
- Catat keputusan arsitektur penting di `docs/ADR/`.

Mulai dari **M0**. Sebelum menulis kode, baca dulu hasil ekspor desain di repo ini dan sampaikan rencana singkat M0 kepada saya.
