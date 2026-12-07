# ADR 0019 · Penahanan tanda sesudah jeda napas maksimal ±2,5 s

- Status: diterima (2026-12-07)

## Konteks

Sesudah jeda napas, tanda Salah/terlewat ditahan (§5.5, ADR 0007) supaya waqaf lalu ibtida' (mengulang) tidak
memicu koreksi. Tanda dilepas sesudah 2 kata benar melewati yang ditahan, atau sesudah 40 frame (3,2 s) bicara. Di
rekaman uji, jeda kesalahan → suara 6–9 s. Rinciannya:

- kata yang salah adalah kata terakhir sebelum jeda napas (±3,4–3,8 s di rekaman);
- kesalahan baru bisa diputuskan saat bacaan berlanjut;
- tanda baru lepas ±3,6–4,2 s sesudah suara kembali: model mendengar huruf pertama ±0,4 s kemudian, ditambah
  penahanan 3,2 s dan tunggu langkah.

## Keputusan

- `holdSoftFrames = 20` (1,6 s): tanda yang ditahan dilepas sesudah 20 frame bila **sudah ada satu kata baru terbaca
  benar** melewati yang ditahan (pembaca kembali ke jalur), dan penahanan itu dimulai oleh **jeda napas sungguhan**
  (sunyi ≥ 1,1 s menurut level mic, sama dengan deteksi waqaf).
- Selama pembaca masih mengulang, atau penahanan dimulai hanya oleh blank panjang model (mis. saat madd), aturan lama
  (40 frame / 2 kata benar) tetap berlaku.

## Hasil

Rekaman Qahtani An-Naba berisi 18 kesalahan, diputar ulang offline (`tools/make_feed_case.py` + `FeedTest`, langkah
560 ms + inferensi ±250 ms), dan di Note 9:

| Tanda sesudah jeda napas, dari bacaan berlanjut | Sebelum | Sesudah |
| --- | --- | --- |
| Offline: p50 / maks | 1,85 / 4,17 s | 1,85 / **2,49 s** |
| Note 9: maks | 4,25 s | **2,60 s** |

| Suara palsu per kata benar | Sebelum | Sesudah |
| --- | --- | --- |
| Harness 560 ms | 0,98% | 0,98% |
| Harness 160 ms | 0,75% | 0,75% |
| Rekaman bersih / berisi kesalahan | 0 / 0 | 0 / 0 |

Salah palsu, recall, ulangan alami, dan kontrol jeda tidak berubah di harness.

Sudah dicoba dan ditolak: memotong batas penahanan untuk semua penahanan (20 frame). Hasilnya suara palsu harness 1,26%
dan Salah palsu 2,3%, karena penahanan juga memberi waktu jalur merevisi tanda yang keliru.

## Batasan

Total awal kesalahan → suara tetap 6–7 s bila kesalahan tepat sebelum jeda napas panjang: jeda pembaca itu sendiri
(3–4 s) tidak bisa dipotong. Kesalahan baru pasti setelah pembaca melanjutkan, dan memutuskannya di tengah jeda
berisiko di waqaf.
