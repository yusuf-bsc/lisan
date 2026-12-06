# ADR 0007 · Skor kata, Ragu vs Salah, ulangan, Salah dini

- Status: diterima (2026-12-06)

## Konteks

Harness §8 lama hanya berisi bacaan sintetis yang disusun dari klip per kata. Setelah ditambah bacaan natural, angka
ternyata jauh lebih buruk:

- Alarm palsu Salah pada ayat natural yang dibaca benar: **11,6%**, sedangkan pada sintetis hanya 3%.
- Ulangan natural: 23/40 kasus berbunyi.

Kasus ulangan natural dibuat dengan memotong audio ayat Qahtani/Husary di batas kata hasil forced alignment CTC
(`tools/make_harness.py natural`). Untuk tiap kasus ada pasangan kontrol `pause_nat`: audio dan jeda yang sama, tetapi
tanpa mengulang.

Dua pengamatan:

1. Dalam bacaan bersambung, satu-dua token memang tidak dilafalkan atau dilafalkan lain (washal, alif lam, harakat
   akhir). Skor kata "token terburuk" langsung menjatuhkan kata yang sebenarnya benar.
2. Pada ulangan sintetis, model mengeluarkan **hanya blank** untuk bagian yang diulang. Pada audio ayat natural,
   ulangan tetap ditranskripsi. Artinya ulangan sintetis sebagian besar mengukur artefak.

## Keputusan

1. **Salah** memakai **rata-rata** goodness token per kata (`Aligner.Seg.score`). **Ragu** memakai token terburuk
   (`Seg.worst`) dengan ambang sendiri (−6), dan tidak pernah memutar suara. Ambang dipilih dengan grid search di
   harness yang sudah memuat bacaan natural: Salah −6, ok −3, filler 2,5.
2. Akibatnya, **harakat tertukar di Mode Ketat menjadi Ragu, bukan Salah**, karena hanya menyentuh satu token. Harakat
   keluaran model di HP tidak cukup andal untuk memutar koreksi.
3. **Jeda napas** (≥ 14 frame blank, 1,1 s): keputusan Salah/terlewat untuk kata sesudah titik jeda, serta suara
   lompatan posisi, ditahan sampai 2 kata berikutnya terkonfirmasi. Sesudah itu dicek ulang, dan kata yang ternyata
   dibaca benar dibatalkan.
4. **Petunjuk otomatis** (macet 3 s) memakai level mic: hanya muncul kalau mic benar-benar sepi (< −45 dBFS), bukan
   sekadar model mengeluarkan blank.
5. **Salah dini di tengah kata:** sejak kata terakhir yang terkonfirmasi, kalau ada ≥ 2 huruf yang bukan milik 3 kata
   berikutnya maupun 7 kata ke belakang (target ulangan), kata berikutnya dinyatakan Salah tanpa menunggu kata
   sesudahnya. Aturan ini tidak bergantung pada state jalur, karena dengan CTC yang peaky jalur terbaik biasanya
   diam di blank kata sebelumnya.

## Hasil (harness 560 ms, Ketat)

| | Sebelum | Sesudah |
| --- | --- | --- |
| Recall terlewat / tertukar / lompat | 96 / 96 / 93% | 95 / 96 / 95% |
| Alarm palsu Salah, semua kata benar | 5,7% | 3,2% |
| — ayat natural / natural + jeda / ulangan natural | 11,6 / 15,4 / 20,2% | 4,0 / 4,8 / 6,3% |
| Alarm palsu Ragu | 11,6% | 5,6% |
| Bunyi **akibat** ulangan (vs kontrol) | 10/40 | 4/40 |
| Latensi Salah p50 (terlewat / tertukar) | 2319 ms (1567 / 2539) | 1883 ms (1776 / 1939) |

Penahanan sesudah jeda hanya berpengaruh kecil di harness: bunyi akibat ulangan sama dengan tanpa penahanan.
Penahanan tetap dipakai karena murah dan diminta (§5.5). Penyumbang terbesar adalah skor rata-rata dan level mic.

## Batasan

- Salah dini hanya menangkap pengganti yang hurufnya asing bagi kata-kata di sekitarnya. Kata pengganti yang mirip
  (mutasyabihat) tetap diputuskan lewat jalur biasa, yang lebih lambat.
- Ambang level mic −45 dBFS tetap (`shortcut:` di `Murojaah.kt`), dan belum diuji di ruangan sungguhan.
- Pemeriksa tingkat 2 (§5.4: model full-context pada potongan pendek) tidak dibuat. Satu-satunya model yang ada adalah
  model streaming, dan Note 9 tidak punya sisa CPU untuk inferensi kedua.
