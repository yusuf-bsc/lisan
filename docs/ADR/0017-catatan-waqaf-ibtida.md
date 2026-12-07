# ADR 0017 · Catatan waqaf dan ibtida'

- Status: diterima (2026-12-07)

## Keputusan

- **Berhenti** = sunyi ≥ 1,1 s menurut level mic (`STOP_MS`), sesudah ada kata yang dibaca. Tanda waqaf diambil dari
  teks Utsmani kata (ۖ ۗ ۚ ۛ ۙ ۘ).
- **Catatan** (Ringkasan, "otomatis, bisa keliru", tanpa suara):
  - berhenti tepat sesudah kata bertanda ۙ (لا);
  - kata sesudah tanda ۘ (lazim) terbaca tanpa berhenti di antaranya;
  - berhenti di paruh pertama sebuah kata. Di ujung kata penyelaras kadang belum menyamakan huruf terakhir, dan di
    harness itu sempat menjadi catatan palsu;
  - **ibtida' dari tengah kalimat**: berhenti di tengah ayat tanpa tanda waqaf, lalu langsung melanjutkan dari kata
    berikutnya. Mengulang dari belakang, sesudah berhenti di tanda waqaf atau di akhir ayat, tidak dicatat.
- **Memutus idhafah tidak dicek**, karena butuh data i'rab yang tidak kita punya.
- Data: juz 30 hanya punya ۖ/ۚ/ۜ. Tanda لا dan مـ ada di paket juz 1–10 (mis. 2:25 ۙ, 2:26 ۘ).

## Hasil

- Unit test: semua jenis catatan, dan ulang-dari-belakang tidak dicatat.
- Harness, 2 sesi satu surat penuh bacaan benar: 0 catatan palsu (sebelum aturan paruh pertama: 1).
- Note 9: lihat STATUS.md.
