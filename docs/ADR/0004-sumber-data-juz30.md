# ADR 0004 · Sumber data Juz 30 (M1 native)

- Status: diterima (2026-12-05)

## Konteks

BRIEF v2 §4 menjadikan Quran Foundation Content API sumber utama, dengan kredensial dari `.env`. Saat ini
`QF_CLIENT_ID` dan `QF_CLIENT_SECRET` di `.env` **kosong**, jadi dipakai sumber terbuka yang setara.

## Keputusan

`tools/fetch_juz30.py` mengambil dari layanan publik Quran.com, yang juga dioperasikan Quran Foundation, tanpa
kredensial:

| Data | Sumber |
| --- | --- |
| Kata per halaman 582–604 (`id`, `verse_key`, `position`, `page_number`, `line_number`, `char_type_name`, `code_v2`, `text_uthmani`) | `api.quran.com/api/v4/verses/by_page/{p}` |
| Font QCF V2 per halaman | `static.qurancdn.com/fonts/quran/hafs/v2/ttf/p{N}.ttf` |
| Audio per kata | `audio.qurancdn.com/wbw/{sss}_{aaa}_{www}.mp3` |
| Token model per ayat | `quran.json` dari repo model `yousifgamalo/quran-asr-onnx` |

- QUL (qul.tarteel.ai) tidak dipakai, karena unduhannya butuh akun dan isinya sama.
- Baris kepala surat dan basmalah tidak ada di API. Keduanya diturunkan dari dua baris sebelum `x:1` (bisa pindah ke
  baris 15 halaman sebelumnya, misalnya 584→585). Skrip berhenti kalau ada baris kosong yang tidak terjelaskan.
- Token per kata didapat dengan memecah `token_ids` ayat di token yang diawali `▁`. Jumlahnya harus sama dengan
  jumlah kata mushaf, atau skrip berhenti. Kekhasan data model: `quran.json` menempelkan basmalah ke 95:1 (dan
  mungkin ayat lain), jadi 4 kata basmalah dibuang kalau muncul.
- Audio per kata: di-decode, hening depan dan belakang dipangkas (−30 dB dari puncak, sisa 10 ms), dinormalisasi ke
  −1 dBFS, lalu disimpan sebagai Ogg Opus 32 kbps 48 kHz.
- Aset hasil skrip **tidak di-commit**. Buat ulang dengan `tools/.venv/Scripts/python tools/fetch_juz30.py`.

## Lisensi (perlu dikonfirmasi sebelum rilis publik)

- Font QCF V2: King Fahd Glorious Qur'an Printing Complex, didistribusikan lewat Quran.com. Bebas dipakai untuk
  aplikasi non-komersial, dengan atribusi.
- Teks dan layout: Quran.com / Quran Foundation (Tanzil untuk teks model). Atribusi di layar Tentang.
- **Audio per kata Quran.com: syarat redistribusi di dalam APK belum terverifikasi.** Ini dicatat di
  `docs/STATUS.md` sebagai hal yang harus dikonfirmasi pemilik produk sebelum upload ke GitHub Releases.
- Model: CC-BY-NC-4.0, cocok dengan Lisan yang gratis. Atribusi di Tentang dan README.

## Hasil (2026-12-05)

- 564 ayat, 2.308 kata, 74 baris kepala surat/basmalah (37 surat). Semua 15 baris di 23 halaman terjelaskan.
- Hening depan yang dipangkas: median 80 ms, maksimum 560 ms.
- Ukuran aset: `juz30.json` 588 KB, font 6,7 MB, audio Opus 18 MB.
