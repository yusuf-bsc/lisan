# ADR 0006 · Audio I/O dan keputusan kecil UI

- Status: diterima (2026-12-06)

## Audio

- **Input: `AudioRecord`**, sumber `VOICE_RECOGNITION`, 16 kHz mono float, `AcousticEchoCanceler` bila tersedia. Tidak
  memakai Oboe/AAudio.
  - Capture → read terukur 0,3–0,8 ms di Note 9.
  - Penentu latensi adalah chunk 560 ms (ADR 0005), bukan jalur mic, jadi Oboe tidak akan mengubah angka akhir.
  - Oboe butuh NDK dan JNI, yang menambah ukuran toolchain dan kode native tanpa manfaat terukur.
- **Waktu capture** diambil dari `System.nanoTime()` (CLOCK_MONOTONIC), jam yang sama dengan `AudioTimestamp`
  pemutar. Gating mic memakai waktu capture: audio yang direkam antara mulai putar dan selesai putar + 200 ms diabaikan.
- **Output koreksi: `AudioTrack`** low-latency, 48 kHz, mode stream, ditulis per blok 5 ms supaya barge-in bisa berhenti
  cepat (fade 30 ms).
  - Klip Opus di-decode ke PCM lebih dulu dengan MediaCodec di thread latar saat sesi mulai, sekitar 100 ms per kata.
  - Play → sampel pertama keluar: p50 16,8 ms, p95 23,6 ms (Note 9).

## UI

- **Langit Beranda** mengikuti jam HP dalam 5 blok tetap (Subuh 03.30–06, Zhuhur 06–15, Ashar 15–17.45,
  Maghrib 17.45–19, Isya sisanya). Jadwal salat sungguhan butuh lokasi, dan aplikasi tidak meminta izin lokasi.
- **Tanggal Hijriah** memakai kalender tabular (aritmetika), bukan rukyat atau Umm al-Qura. Bisa selisih satu hari.
- **Sapaan tanpa nama** ("Assalamu'alaikum"), karena aplikasi tidak punya profil (§7: tanpa tombol profil).
- **Hari beruntun** dihitung dari tanggal sesi di database lokal. Pil hanya tampil kalau nilainya > 0.
- **Nomor halaman** di bawah mushaf memakai angka Arab dari font KFGQPC HAFS yang sudah dibundel, bukan Noto Naskh
  seperti di desain, supaya tidak menambah font.
