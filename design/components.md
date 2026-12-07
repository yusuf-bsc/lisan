# Lisan · Daftar komponen

Semua ukuran dalam px pada frame 390×844 (iPhone). Versi Android 360×800 memakai komponen yang sama dengan lebar mushaf menyesuaikan. Nilai warna dan teks ada di `tokens.json` / `tokens.css`. Nama komponen sama dengan nama di file `Lisan Murojaah.figcraft` (halaman **Komponen**).

Arah: mushaf **RTL**, UI **LTR**. Lihat `HANDOFF.md` bagian "Arah teks".

---

## 1. Kata mushaf

Satu kata mushaf (atau satu tanda akhir ayat ۝) = satu elemen. Properti: **Status** (varian), **Teks** (teks kata), **Huruf awal** (untuk petunjuk tingkat 1).

Kotak kata: tinggi 37, padding `3 1 4 1`, radius 6, lebar mengikuti glyph (contoh di desain: 58). Font KFGQPC Uthmanic Script HAFS 19/30, warna `#ECE7DC`. Di aplikasi, glyph dirender dengan font QCF V2 per halaman (lihat HANDOFF).

| Varian di desain | State di kode | Tampilan | Ukuran contoh |
| --- | --- | --- | --- |
| Tersembunyi | `hidden` | Glyph transparan (lebar tetap), bar `#1C1C1E` radius 6, inset atas/bawah 8, kiri/kanan 2 (tinggi 21) | 58×37 |
| Terbuka | `revealed` | Teks `#ECE7DC`, tanpa hiasan | 58×37 |
| Ragu | `suspect` | Teks tetap terang, garis bawah **bergelombang** `#F5C451` 1,5 px, offset 6 | 58×37 |
| Salah | `error` | Teks `#FF5A5F`, latar `#FF5A5F` 12%, radius 6. Rincian di Chip kesalahan | 58×37 |
| Terlewat | `skipped` | Glyph transparan, bingkai **putus-putus** 1,5 px `#5A5A5E` (dash 3/3), radius 6 | 61×40 |
| Dikoreksi sendiri | `self_corrected` | Teks terang, garis bawah **lurus** 2,5 px `#3DD6B5` | 58×39,5 |
| Petunjuk | `hinted` | Bar `#1C1C1E` + garis 1 px `#1FB57A` 50% + pendar 12 px `#1FB57A` 40%. Huruf awal (teks Unicode, `#ECE7DC`) menempel di **sisi kanan** kata | 58×37 |
| Sedang dikoreksi | `correcting` | Latar `#1FB57A` 18%, garis 1 px 60%, pendar 12 px 50%, teks `#FFFFFF`. Ikon speaker 14×12 `#3DD68C` di **sisi kanan** kata (jarak 3). Gelombang suara 6 bar (lebar 2, tinggi 2/3/4/3/4/2, jarak 2) di bawah kata | 80×37 |
| Dikoreksi setelah disimak | `corrected_after_listen` | Teks terang, garis bawah **titik-titik** 2 px `#3DD6B5`, offset 6 | 58×37 |
| Posisi baca | tidak ada (lapisan, bukan state) | Garis 1,5 px `#C7C7CC`, ujung membulat, inset 3 di kiri/kanan, 2,5 dari bawah kotak kata | 58×37 |

Catatan:
- Ada 9 state kata ditambah **Posisi baca**. Di file desain, Posisi baca dibuat sebagai varian supaya bisa ditampilkan. Di kode, ia lapisan terpisah yang bisa menempel di kata dengan state apa pun (lihat HANDOFF).
- Tiap state dibedakan oleh **bentuk** (gelombang, lurus, titik-titik, putus-putus, latar), bukan hanya warna.
- Tanda akhir ayat ۝ memakai komponen yang sama dengan state `revealed`. Di Mode Ketat angka ayat disembunyikan (۝ kosong). Di Mode Lancar angka Arab-Indik tampil (١، ٢، ٣ …).

## 2. Baris mushaf (tata letak, bukan komponen)

- Lebar 358 (margin layar 16 kiri/kanan), tinggi baris 37, 15 baris per halaman.
- Kata disusun **dari kanan ke kiri**, rata penuh (`justify-content: space-between` di dalam kontainer `dir="rtl"`).
- Baris 1 halaman 582 = Kepala surat, baris 2 = basmalah (teks tengah), baris 3–15 = ayat.
- Penanda rub' hizb ۞ di margin luar: KFGQPC 13/22, `#8A8A8E`, 9×22.

## 3. Kepala surat

| Properti | Nilai |
| --- | --- |
| Ukuran | 358×38 |
| Bingkai luar | garis 1 px `#6A6A6E`, radius 6 |
| Bingkai dalam | 350×30, inset 4, isi `#ECE7DC` 3%, garis 1 px `#3A3A3C`, radius 4 |
| Sekat | 2 garis vertikal 1×30 `#3A3A3C` di x = 40 dan x = 317 |
| Ornamen | ۞ KFGQPC 18/30 `#8A8A8E` di kiri dan kanan |
| Nama surat | Properti **Nama surat**, KFGQPC 18/28 `#ECE7DC`, di tengah |

Aset: `assets/ornamen/kepala-surat.svg` (bingkai tanpa nama), `kepala-surat-contoh-an-naba.svg`, `ornamen-rub-hizb.svg`.

## 4. Tombol mic

Wadah 104×104, tombol bulat 72×72, ikon 24.

| Varian | Tampilan |
| --- | --- |
| Idle | Tombol `#1FB57A`, ikon mic `#04120C` |
| Aktif | + cincin dalam 88 (isi `#1FB57A` 10%, garis 2 px 60%) + cincin luar 104 (garis 1,5 px 30%), berdenyut pelan. Level suara 33×16 di bawah |
| Dijeda | Tombol `#2C2C2E`, ikon `#ECE7DC`, cincin 88 garis 2 px `#8A8A8E`. Label "Dijeda sebentar" |
| Nonaktif | Tombol `#1C1C1E` + garis 1 px `#3A3A3C`, ikon mic-mati `#8A8A8E` (izin ditolak) |

**Level suara**: 6 bar lebar 3, radius 1,5, tinggi 5/10/15/8/12/6, jarak 3, warna `#1FB57A`. Ukuran 33×16.

## 5. Kontrol bawah murojaah

Tinggi 112, lebar penuh. Tiga tombol: **Petunjuk** (84×60, ikon 24 + label Inter Medium 12 `#A1A1A6`, radius 14), **Mic** (komponen di atas, tengah), **Mode Ketat/Lancar** (84×60, sama dengan Petunjuk). Saat petunjuk aktif, label berubah "Petunjuk 1/3" dengan latar aksen lembut. Tap area mushaf menyembunyikan/menampilkan header dan kontrol.

## 6. Header murojaah dan footer

- Header 358×36, `space-between`: kiri "Juz 30 · Hizb 59", kanan nama surat. Inter Medium 13 `#8A8A8E`.
- Nomor halaman: Noto Naskh Arabic 14 `#8A8A8E`, angka Arab-Indik (٥٨٢), tengah.
- Teks bantu: Inter Regular 14 `#A1A1A6`, lebar 342, tengah.

## 7. Chip kesalahan

Tinggi 36, radius 10, isi `#2A1215`, garis 1 px `#FF5A5F` 40%, padding `4 10`. Muncul di atas kata salah dengan penunjuk segitiga 12×6.

| Varian | Isi (urutan baca) |
| --- | --- |
| Harakat (202×36, jarak 4) | "تِ" (KFGQPC 19/26 `#FF8A8E`) → "→ seharusnya" (Inter 13 `#A1A1A6`) → "تَ" (KFGQPC 19/26 `#ECE7DC`) → "(fathah)" (Inter SemiBold 13 `#ECE7DC`) |
| Tertukar (209×36, jarak 6) | "Tertukar dengan:" (Inter SemiBold 13 `#FF8A8E`) → frasa Arab (KFGQPC 17/26 `#ECE7DC`) |

Chip adalah UI LTR berbahasa Indonesia. Hanya potongan Arab di dalamnya yang RTL (bungkus dengan `dir="rtl"` / `<bdi>`).

## 8. Banner mutasyabihat

358×70, radius 16, isi `#3B2F0C`, garis 1 px `#F5C451` 35%, padding `12 12 12 16`, jarak 12. Pesan Inter Medium 14/20 `#FBE7B0`. Tombol "Kembali" 87×44, isi `#F5C451`, radius 12, label Inter SemiBold 14 `#1A1405`.

## 9. Toast "Bagus, sudah dibenarkan"

226×42, radius 14, isi `#0E2A22`, garis 1 px `#3DD6B5` 40%, padding `8 14 8 10`, jarak 8. Ikon centang 24 + teks Inter Medium 14 `#ECE7DC`. Posisi di atas kontrol bawah.

## 10. Kartu jadwal (Beranda)

| Varian | Ukuran | Tampilan |
| --- | --- | --- |
| Aktif | 358×76 | Isi `#F4F1EA`, radius 16, padding `0 14 0 20`. Nama surat Inter SemiBold 17 `#111113`, halaman Inter 13 `#55555A`. Tombol mulai bulat 48 `#1FB57A` + ikon mic `#04120C` |
| Biasa | 358×56 | Tanpa isi, opasitas 62%. Surat Inter Medium 16 putih, halaman Inter 14, `space-between` |
| Selesai | 358×56 | Opasitas 72%, ikon centang 24, surat, halaman, skor Inter SemiBold 15 `#6FF0CF` |

Properti: **Surat**, **Halaman**, **Skor**.

## 11. Sheet

| Sheet | Ukuran | Gaya |
| --- | --- | --- |
| Jadwal (Beranda) | 390×400, y = 444 | Isi `#0B0B0C` 60% + blur 28, radius atas 24, padding `8 16 0 16`, jarak 4. Pegangan 36×4 putih 30% |
| Izin / Unduh (Onboarding) | 390×344, y = 500 | Isi `#0B0B0C` 70% + blur 28, radius atas 24, padding `28 24 0 24`, jarak 12 |
| Pilih rentang | 390×780 | Isi `#111113`, radius atas 24, padding `8 16 0 16`, jarak 12. Latar redup di belakang |

## 12. Tombol

| Jenis | Ukuran | Gaya |
| --- | --- | --- |
| Utama | lebar penuh × 52 | Isi `#1FB57A`, radius 14, label Inter SemiBold 16 `#04120C` |
| Sekunder (garis) | lebar penuh × 48 | Garis 1 px putih 25%, radius 14, label Inter SemiBold 15 |
| Teks | lebar penuh × 44–48 | Tanpa isi, radius 14 |
| Ikon bulat | 44×44 | Radius 22 (pengaturan, tutup) |
| Putar (Ringkasan) | tinggi 44, radius 22 | "Bacaanmu": isi `#1C1C1E`, ikon putar. "Yang benar": isi aksen 12%, garis aksen 40%, ikon speaker, label `#3DD68C` |

Semua target sentuh minimal 44.

## 13. Pilih rentang

- Tab segmen 358×52 (isi `#1C1C1E`, radius 12, padding 4): 3 tab 114×44 radius 9, tab aktif `#2C2C2E`. Surat | Juz | Halaman.
- Kolom cari: label Inter Medium 13 `#A1A1A6`, input 358×48 isi `#1C1C1E` radius 12.
- Baris daftar 358×56, radius 12, jarak 2: nomor surat (Inter Medium 13 `#8A8A8E`), nama + info. Baris terpilih: isi aksen 12%, garis aksen 40%, ikon centang.
- Bilah bawah 390×104 (isi `#111113`, garis atas `#2C2C2E`) dengan tombol utama "Mulai murojaah · An-Naba'".
- State "Tidak ditemukan" tersedia.

## 14. Ringkasan sesi

- Skor Inter ExtraBold 56 `#ECE7DC`, rentang dan keterangan Inter Medium 14 `#A1A1A6`.
- Statistik: grid 2×2, kartu 175×58 isi `#111113` radius 16, padding `10 14`.
- Daftar kesalahan: kartu `#111113` radius 16, baris dipisah garis `#2C2C2E`. Tiap baris: kata Arab KFGQPC 22/34 `#FF5A5F`, jenis + ayat Inter SemiBold 13, penjelasan Inter 13/18 `#A1A1A6`, dua tombol putar.
- Bilah aksi tetap di bawah (390×144): "Ulangi bagian yang salah" (utama) dan "Selesai". Daftar bisa di-scroll di belakangnya.

## 15. Pengaturan

Grup bertajuk (Inter SemiBold 13 `#A1A1A6`) berisi kartu `#111113` radius 16, baris dipisah garis `#2C2C2E`, padding baris `10–14 16`.

- **Koreksi suara**: segmen Langsung / Di akhir ayat / Mati (wadah 326×44 `#1C1C1E` radius 10, segmen 105×38 radius 8, aktif `#2C2C2E`), lalu slider Volume suara koreksi.
- **Murojaah**: Mode default (Ketat/Lancar), Sembunyikan nomor ayat saat murojaah (default aktif di Mode Ketat), Getar saat salah, Nada pelan saat salah.
- **Tampilan**: Ukuran teks mushaf (slider), Tema layar depan (ikuti waktu salat / tetap).
- **Penyimak**: Model suara offline "Terunduh · 23 MB".

## 16. Toggle

51×31, radius 16, kenop putih 27. Nyala `#1FB57A`, Mati `#3A3A3C`.

## 17. Beranda (elemen layar depan)

- Latar: **gambar ilustrasi per waktu** dari `assets/latar/` (6 waktu: Subuh, Zhuhur, Ashar, Maghrib, Isya, Sepertiga malam), `object-fit: cover`, `object-position: center`, warna cadangan selama gambar dimuat. Aturan jam ada di token `beranda.schedule` dan di HANDOFF.
- Warna "tinta" (sapaan, judul, target, label streak, ikon) per waktu ada di token `beranda.*.ink`. Subuh dan Isya memakai putih, waktu lain memakai warna gelap yang diambil dari gambarnya.
- Tombol pengaturan 44×44 kanan atas. **Tidak ada tombol profil.**
- Sapaan Inter Medium 15 (opasitas penuh, supaya kontras di atas gambar), judul "Lanjut murojaah" Inter ExtraBold 44/48 −0,8, target Inter SemiBold 17.
- Judul di Isya diberi bayangan gelap tanpa offset (`beranda.isya.titleShadow`) karena bulan sabit berada di belakang kata "murojaah".
- Streak: pill 146×34, isi tinta 12% (tinta putih) atau 8% (tinta gelap), radius 12, ikon api + Inter SemiBold 13.
- Info hari: **Pill tanggal** (tinggi 22, radius 8, padding `3 8`, latar `beranda.*.datePillBg` + blur 12) berisi tanggal Hijriah Inter Medium 13, dan pill waktu salat (isi tinta, teks `pillText`, Inter SemiBold 13). Di Sepertiga malam pill menulis "Sepertiga malam".
- Status bar: Terang (ikon putih) di Subuh dan Isya, Gelap di waktu lain.
- State "Jadwal kosong" tersedia (memakai latar Isya).

## 18. Onboarding

- Langkah 1: Izin mikrofon, dengan janji privasi.
- Langkah 2: Unduh model dan suara koreksi: bar progres 342×8 (latar putih 15%, isi `#1FB57A`, radius 4), status Inter Medium 14.
- State 2b: Unduhan terhenti (progres dan status `#FF8A8E`, tombol "Lanjutkan unduhan").

## 19. Ikon

Garis 2 px, ujung membulat, kotak 24×24, warna `currentColor` (di desain `#ECE7DC`, atau `#04120C` di atas tombol hijau).

`mic`, `mic-mati`, `petunjuk`, `mode`, `pengaturan`, `centang`, `putar`, `api`, `cari`, `kembali`, `lanjut`, `unduh`, `tutup`, `ulangi`, `gembok`, `speaker` (lihat `assets/ikon/`).

`Ikon/Profil` masih ada di file desain tapi tidak dipakai dan tidak diekspor, karena brief melarang tombol profil.

## 20. Status bar

Tinggi 47. Varian **Terang** = ikon dan jam putih (dipakai di latar gelap: Subuh, Maghrib, Isya, Onboarding, semua layar gaya B). Varian **Gelap** = ikon gelap (dipakai di langit terang: Zhuhur, Ashar). Di aplikasi PWA ini milik sistem; cukup atur `theme-color` dan warna ikon status bar sesuai latar.
