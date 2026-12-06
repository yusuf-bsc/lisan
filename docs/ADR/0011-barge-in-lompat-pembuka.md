# ADR 0011 · Barge-in, pencari lompat tingkat huruf, isti'adzah/basmalah, kelas huruf Lancar

- Status: diterima (2026-12-06)

## Keputusan

1. **Barge-in.**
   - Audio yang terekam selama koreksi (atau petunjuk) berbunyi **tidak lagi dibuang**. Audio itu masuk ke penyelaras
     dengan log-prob token yang mengeja huruf kata yang sedang diputar qari ditekan ke −30 (masking). Isinya sudah kita
     ketahui, jadi tidak perlu mengandalkan peredam gema.
   - Koreksi berhenti seketika, dengan fade 30 ms, setelah 2 frame berturut-turut berisi huruf lain.
   - Kata yang segmennya tumpang tindih dengan frame pemutaran **tidak pernah dinyatakan Salah atau terlewat**: kata
     itu dianggap dibaca. Salah dini juga tidak diputuskan di jendela itu.
2. **Pencari lompat (`AyahSpotter`)** memakai pembanding huruf imla'i yang sama dengan penyelaras (ADR 0010):
   - setiap awal ayat dan lanjutan yang diharapkan diskor atas 4 kata pertamanya;
   - huruf pertama kandidat tidak boleh dilewati (kecuali huruf panjang);
   - lompat diputuskan kalau ada ≥ 1 huruf asing (huruf persis, di kedua mode), kandidat unggul ≥ 3, kata pertamanya
     selesai, dan ≥ 5 hurufnya cocok;
   - di awal sesi (belum ada kata dibaca), spotter juga menentukan posisi awal tanpa syarat huruf asing.
3. **Isti'adzah dan basmalah** di awal sesi menjadi kata pembuka opsional di penyelaras dan tidak pernah dinilai.
   Untuk rentang yang dimulai di 1:1, hanya isti'adzah. Kata pembuka hilang begitu bacaan masuk ke rentang, karena
   kalau tetap hidup ia bisa mengunci jalur, sama seperti bug START (ADR 0009).
4. **Lancar menyamakan huruf yang dekat makhrajnya:** ع/ا, ح/ه, ص/ث/س, ض/د, ظ/ز/ذ, ط/ت, ق/ك. Ketat ("makhraj &
   huruf") tetap membedakannya.
   - Kasus عَمَّ yang selalu ditandai di awal sesi Qahtani **bukan** karena basmalah: klip itu tidak berisi basmalah.
     Model mendengar ع Qahtani sebagai أ ("أَمَّ"), sedangkan Husary terdengar "عَم".

## Hasil

Harness, langkah 160 ms, Lancar:
- recall lompat 71% → **93%**, lompatan palsu 0;
- Salah palsu 1,4%, sesi panjang 0%, kasus pembuka 0%.

Note 9: lihat STATUS.md.

## Batasan

- **Posisi baru sesudah lompat:** p50 1,8–2,1 s (target 1,5 s). Tanpa syarat huruf asing bisa 1,7 s, tetapi muncul
  4–17 lompatan palsu di harness. Batasnya ada pada kecepatan model mengeluarkan huruf ayat baru.
- **Masking menekan seluruh token yang hurufnya ada di kata yang sedang diputar.** Kalau pembaca menimpa koreksi
  dengan kata yang hurufnya sama, kata itu bisa kehilangan bukti, tetapi tidak akan ditandai karena tumpang tindih.
- **Basmalah di antara dua surat** dalam satu rentang belum ditangani sebagai pembuka.
