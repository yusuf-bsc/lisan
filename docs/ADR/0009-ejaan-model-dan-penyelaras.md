# ADR 0009 · Ejaan model, token yang dilewati, state START

- Status: diterima (2026-12-06)

## Konteks

Uji sesi panjang (An-Naba utuh, Qahtani di HP lewat feed dan di harness) memperlihatkan tiga masalah yang tidak
terlihat pada kasus pendek:

1. **State START mengunci sesi.** State "sebelum kata pertama" (untuk isti'adzah/basmalah) tetap hidup sepanjang
   sesi. Biayanya per frame lebih murah dari filler, dan satu-satunya jalan keluarnya adalah kata pertama rentang.
   Pada bacaan natural, jalur terbaik bisa pindah ke START dan **macet puluhan detik**. Contoh di harness: kata 17,
   dari detik 38 sampai 84. Karena jalur START tidak punya riwayat segmen, kata-kata yang bermasalah juga tidak
   pernah diputuskan, sehingga alarm palsu tampak rendah.
2. **Ejaan model ≠ token yang diharapkan.** Token diharapkan berasal dari `quran.json` model (Utsmani lengkap).
   Dalam streaming, model menulis tanpa sukun, ى → ي, dan memotong token secara berbeda. Contoh: هُمْ diharapkan
   `▁ │ هُمْ`, model menulis `▁ه │ ُ │ م`. Kata lalu hanya bisa "dipaksa" cocok di frame yang buruk: jalur
   tersendat di tengah kata selama beberapa detik dan kata ditandai Salah.
3. Lompatan dinilai dari `lastWord + 1`, padahal `lastWord` tertinggal satu kata atau lebih. Akibatnya posisi yang
   benar dianggap lompatan, lengkap dengan banner "mirip ayat itu sendiri".

## Keputusan

1. **START** hanya hidup sampai jalur mencapai kata awal sejak reset.
2. **Sinkron ulang:** kalau penyelaras tersesat (filler/START ≥ 15 frame) dan pencari posisi menemukan pembaca tidak
   jauh di depan, penyelaras pindah ke sana tanpa banner dan tanpa koreksi. Kata yang terlewati ditampilkan sebagai
   terbaca (tidak diperiksa).
3. **Melewati token:** dari state mana pun di dalam kata, token berikutnya boleh dilewati, mendarat di blank
   sesudahnya, dengan penalti jalur 3 (bisa berantai, termasuk token terakhir).
   - Goodness huruf yang dilewati −10, dihitung di skor rata-rata (Salah) tetapi tidak di token terburuk (Ragu).
   - Harakat yang dilewati dihitung 0 di Lancar dan −7 di Ketat.
   - Kata yang seluruh tokennya dilewati dicatat sebagai terlewat.
4. **Ejaan kedua per kata** (`tokens2`, `tools/observe_tokens.py`): token yang dikeluarkan model saat membaca audio
   qari per kata yang dibundel, per ayat. Ada 743 dari 2308 kata yang ejaannya berbeda; 48 dari 564 ayat dilewati
   karena jumlah kata hasil pemisahan tidak cocok. Penyelaras menerima kedua ejaan; pencari posisi dan spotter
   memakai ejaan model.
5. **Lompatan** dinilai dari posisi baca sekarang (kata di jalur terbaik atau kata terkonfirmasi terbaru). Kembali
   ke ayat yang sama atau ke 8 kata sebelumnya adalah ulangan. Spotter hanya boleh melompat kalau ada huruf asing.
6. Ambang dituning ulang dengan sesi panjang ikut dihitung: Salah −8, ok −4, Ragu −6, filler 4, penalti lewat
   token 3.

## Batasan

- Ejaan kedua berasal dari satu qari (audio per kata). Gaya qari lain tetap memunculkan ejaan yang tidak cocok, dan
  sisa alarm palsu sesi panjang (Ketat ±12%, Lancar ±7%) sebagian besar berasal dari sini. Penyelesaian tuntasnya
  adalah penyelarasan di tingkat huruf (posterior token dipetakan ke huruf) atau fine-tuning model ke ejaan
  Utsmani. Belum dikerjakan.
- **Harakat tertukar tidak bisa dideteksi andal.** Model sering tidak menulis harakat pada bacaan yang benar,
  sehingga harakat yang tidak ada tidak bisa dibedakan dari harakat yang salah. Percobaan "harakat asing → Ragu"
  menaikkan alarm palsu Ragu ke 11–13%, jadi dibatalkan.
