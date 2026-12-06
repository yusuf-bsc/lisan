# ADR 0010 · Penyelaras tingkat huruf (imla'i), ambang suara terpisah

- Status: diterima (2026-12-06). Menggantikan bagian token/ejaan dari ADR 0007 dan 0009.

## Konteks

Salah palsu pada sesi panjang masih ±10% per kata (Note 9) dan 7–12% (harness). Penyebabnya, model menulis kata
dengan ejaan dan potongan token yang lain dari token kanonik (`quran.json`, Utsmani lengkap). Varian ejaan per kata
(ADR 0009) hanya menutup gaya satu qari.

## Keputusan

1. **Teks pembanding = imla'i** per kata (`text_imlaei`, api.quran.com v4, disimpan di `juz30.json` sebagai
   `imlaei`). Utsmani tetap untuk tampilan.
2. **Normalisasi bersama** (`Skeleton`) untuk teks imla'i dan untuk setiap token model:
   - harakat dibuang;
   - أ إ آ ٱ → ا, ى ئ → ي, ؤ → و, ة → ه;
   - hamzah di garis, tatweel, alif khanjariyah, huruf kecil, tanda waqaf, ▁, dan spasi dibuang.
3. **Penyelaras tingkat huruf:**
   - State di dalam kata adalah posisi huruf. Satu token boleh mencakup 1–k huruf, asalkan kerangkanya sama dengan
     huruf-huruf berikutnya. Token tanpa huruf (harakat, ▁) dianggap jeda.
   - Huruf yang tidak ditulis model dilewati dengan penalti jalur 2. Huruf panjang (ا و ي) penaltinya 1,5.
   - Skor Salah = rata-rata goodness per huruf. Huruf yang dilewati bernilai −10, huruf panjang −4.
   - Ragu = run token terburuk yang benar-benar terdengar.
   - Kata yang semua hurufnya dilewati dicatat sebagai **terlewat**.
   - Harakat tidak menentukan apa pun di kedua mode.
4. **Mode:**
   - Lancar adalah default (Salah −2,5, ok −1,25, Ragu −6).
   - Ketat "makhraj & huruf (harakat belum didukung)" lebih ketat pada huruf (Salah −1,5, ok −0,75, Ragu −4).
5. **Suara koreksi jauh lebih ketat daripada tanda merah.** Tanda merah tetap seperti biasa, tetapi suara hanya
   berbunyi kalau salah satu syarat ini terpenuhi:
   - skor kata < −7;
   - Salah dini dengan ≥ 2 huruf asing;
   - kata yang diharapkan sama sekali tidak cocok (jalur filler);
   - kata terlewat.

## Hasil

| Harness, langkah 160 ms | Sebelum (token, Lancar) | Sesudah, Lancar | Sesudah, Ketat |
| --- | --- | --- | --- |
| Salah palsu sesi panjang | 6,6% | 0,3% | 1,7% |
| Salah palsu semua kata benar | 2,0% | 1,3% | 3,1% |
| Suara palsu per kata benar | ≈ Salah palsu | 0,62% | 0,56% |
| Recall tanda terlewat / tertukar | 96 / 88% | 98 / 91% | 98 / 95% |
| Recall suara terlewat / tertukar | – | 92 / 78% | 92 / 78% |
| Recall lompat ayat | 84% | 76% | 76% |

Hasil di Note 9 ada di STATUS.md.

## Batasan

- Recall lompat ayat turun ke 76%, dan pemulihan posisi sesudah lompat p50 ±2,9 s.
- **Barge-in:** frame selama koreksi berbunyi dibuang. Kalau pembaca terus membaca menimpa koreksi, kata-kata di
  jendela itu tidak terdengar oleh penyelaras dan bisa ditandai. Uji feed dengan koreksi Langsung: Salah palsu
  12,9%, sedangkan feed yang sama dengan koreksi Mati 2,6%.
- Kata pertama sesi (عَمَّ) kadang ditandai karena basmalah/isti'adzah sebelumnya.
