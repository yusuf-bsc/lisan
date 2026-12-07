# ADR 0015 · Catatan tajwid per ayat (tajweed-v2 di latar)

- Status: diterima (2026-12-07)

## Keputusan

1. **Model:** Hisnlabs/tajweed-v2 int8 (23 MB, Apache-2.0, tanpa perubahan) dibundel di APK (`assets/tajwid/`).
   - Model ini tidak jalan realtime (M0: jendela geser tidak lolos). Model dijalankan **sekali per ayat**, sesudah
     kata terakhir ayat itu diputuskan, pada audio ayat itu dari rekaman sesi di memori.
   - Frontend-nya log-mel Whisper (`WhisperMel`, port dari `src/ml/mel.ts` M0). Hasilnya sama dengan faster-whisper
     dengan selisih < 1e-4 (unit test).
2. **Rujukan:** `files/tajwid30.json` berisi teks fonetik per ayat (waqaf di akhir ayat) dan rentang aturan tajwid
   dengan posisi katanya. File dibuat di PC dengan `quran-transcript` (MIT) lewat `tools/make_tajwid.py`.
   Mushaf: Hafs, mad wajib 4 harakat.
3. **Perbandingan** (`TajwidCheck`, sama dengan `tools/tajwid_check.py`): teks greedy model disejajarkan huruf demi
   huruf (Levenshtein) dengan rujukan. Catatan muncul hanya bila:
   - mad wajib/lazim terdengar ≤ 2 huruf mad;
   - ghunnah (nun/mim bertasydid, idgham bighunnah) < 2 huruf sengau;
   - ikhfa/iqlab tanpa sengau samar (terdengar izhar);
   - qalqalah tidak terdengar;
   - ta marbutah saat waqaf terdengar ت.
   Mad thabi'i dan panjang mad jaiz tidak dinilai, karena qari berbeda-beda.
4. **Jadwal:**
   - satu thread tersendiri dengan ORT 2 thread;
   - menunggu selama antrean penyimak lebih dari satu langkah;
   - ayat **dilewati** bila status termal HP ≥ sedang;
   - audio ayat diambil dari waktu kata versi penyelaras, digeser −700 / −200 ms (penyelaras mendengar huruf
     ±0,3–0,5 s sesudah diucapkan).
5. **Tampilan:** Ringkasan, bagian "Catatan tajwid (otomatis, bisa keliru)", dengan kata, nama aturan dalam bahasa Arab,
   dan apa yang terdengar. Tidak ada suara atau tanda merah, dan bukan penilaian.

## Hasil

- PC, rekaman benar Qahtani + Husary An-Naba 1–40: 2 catatan palsu dari 86 aturan (keduanya idgham bighunnah
  Qahtani), 154 ms/ayat.
- Note 9: lihat STATUS.md.

## Batasan

- Recall pada kesalahan tajwid sungguhan belum diukur, karena belum ada rekaman pembaca dengan kesalahan tajwid.
- Rujukan baru ada untuk juz 30. Paket juz lain perlu `make_tajwid.py` untuk surat-suratnya.
- Ayat terakhir sesi tidak dicek: kata terakhirnya baru diputuskan saat kata berikutnya terdengar.
- APK bertambah 23 MB.
