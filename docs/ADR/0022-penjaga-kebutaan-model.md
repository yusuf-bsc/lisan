# ADR 0022 · Penjaga kebutaan model: dengar ulang dengan memori model yang bersih

- Status: diterima (2026-12-08)
- Laporan pemilik: An-Naba tidak mau naik dari ayat 4 ke ayat 5. Saat ayat 5 dibaca, aplikasi melompat dan menandai
  Salah. Di Al-Baqarah dan Al-Fatihah penanda juga macet 11–17 detik di akhir ayat.

## Temuan (rekaman pemilik, 2026-12-08 12:09, build debug)

- Ayat 78:5 "ثُمَّ كَلَّا سَيَعْلَمُونَ" dibaca jelas (−30…−40 dB, tidak terpotong). Model tidak menulis satu huruf pun
  selama 14,5 detik.
- Di setiap frame, blank menang dengan yakin. Huruf yang benar ada tepat di bawahnya, lengkap dan berurutan:
  ث −2,5, م −3,1, كَ −3,5, لَّ −3,6, س −4,4, عْ −4,4, ونَ …
- Audio yang sama memberi hasil berbeda menurut riwayat yang dibawa model:

  | Model dimulai | Hasil untuk 78:5 |
  | --- | --- |
  | sejak awal sesi (langkah 560 atau 1120) | kosong |
  | 8 s sebelumnya | kosong |
  | 4 s sebelumnya (memuat "كَلَّا سَيَعْلَمُونَ" ayat 4) | "ثُمَّ كَ" lalu berhenti |
  | 1 s sebelumnya | "ثُمَّ كَلَّا سَيَعْلَمُونَ" utuh |

- Jadi penyebabnya memori (cache) encoder streaming yang menahan keluaran, bukan pengucapan pemilik. Karena model tidak
  menulis apa pun, penyelaras tidak bisa maju, dan petunjuk keluar seakan pembaca lupa.

## Keputusan

1. **Penjaga di `Murojaah`.** Per frame, dihitung frame ketika blank menang tetapi ada token huruf ≥ −5 di bawahnya,
   sejak huruf terakhir yang ditulis. Pada 6 frame (0,5 s):
   - cache encoder dikosongkan (`Recognizer.resetContext`); statistik normalisasi tetap;
   - audio sejak 2 potongan sebelum suara pertama setelah huruf terakhir didengar ulang (paling banyak ±5 s), dalam
     langkah utuh 560 ms;
   - potongan tambahan di awal hanya memanaskan encoder; frame-nya tidak diteruskan;
   - frame hasil dengar ulang masuk ke sesi dengan waktu audio aslinya.
2. **Pengosongan cache di setiap jeda ditolak.** Pada Qahtani, kesalahan huruf naik 0% → 7–14% (setiap pengosongan
   menciptakan awal aliran baru). Pada pemilik juga tidak menolong, karena jeda sebelum ayat 5 hanya 0,4 s.
3. **Alat diagnosis:**
   - `tools/make_replay.py`: keluaran model dari rekaman debug (`.f32`) atau mp3 per ayat, dengan langkah dan penjaga
     yang sama seperti di HP;
   - `ReplayTest`: sesi diputar ulang, beserta kejadian dan huruf model dalam rentang waktu.

## Ukuran

- **Sesi** (`ReplayTest`, Lancar):

  | Rekaman | Tanpa penjaga | Dengan penjaga |
  | --- | --- | --- |
  | Pemilik An-Naba 1–16 | 2 Salah palsu, 1 lompat (dan suara koreksi palsu di HP) | 0 Salah, 0 lompat, 47 kata benar (Ketat: 48, 0 Salah) |
  | Qahtani An-Naba 1–8 | 22/22 | 22/22, penjaga tidak aktif |
  | Husary An-Naba 1–8 | 22/22 | 22/22, penjaga tidak aktif |
  | Husary Al-Baqarah 1–6 | 47/47 | 47/47, penjaga aktif sekali tanpa akibat |

- **Ambang 6 frame** dipilih dari 6/8/10. Pada ambang 10, "الَّذِي" (78:3, kata pendek) tetap Salah.
- **HP** (Note 9, rekaman pemilik diputar sebagai input mic, kode Kotlin):
  - 48 kata benar, tanpa lompat;
  - 78:4 → 78:5 lolos;
  - 9 kali dengar ulang (0,3–1,4 s hitungan). Jeda p50 0,27 s, p95 0,82 s, maksimum 1,7 s (sebelumnya p95 0,29 s,
    tetapi ayat 5 macet 17 s).

## Batasan

- Dengar ulang menambah jeda ±0,3–1,4 s pada saat itu saja.
- Pemicu dan ambang diukur dari satu rekaman pemilik dan tiga rekaman qari. Perlu rekaman pembaca lain.
- Ganti model belum diperlukan untuk kasus ini. Model yang sama menulis ayat 5 dengan benar begitu memorinya bersih.
  Model non-streaming (mis. tajweed-v2 yang sudah ada di APK) menulis fonem, bukan huruf imla'i, dan butuh penyelaras
  baru.
