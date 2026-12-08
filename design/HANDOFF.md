# Lisan · Handoff desain untuk Claude Code

Paket ini berisi desain final aplikasi murojaah **Lisan** (PWA, mobile-first). Pakai komponen, token, tipografi, dan tata letak dari sini. Jangan mendesain ulang. Kalau ada layar atau state yang belum tercakup, buat yang konsisten dengan paket ini dan catat di `DESIGN_GAPS.md` (sesuai brief Bagian 2).

## Isi paket

```
design/
├── HANDOFF.md            catatan interaksi (file ini)
├── components.md         daftar komponen, varian, ukuran
├── tokens.json           token desain (sumber utama)
├── tokens.css            variabel CSS + gaya referensi state kata
├── Lisan Murojaah.figcraft   file desain sumber
├── screens/              PNG @2x tiap layar dan state, urut alur
├── pratinjau-ikon/       01–07 konsep ikon yang tidak dipakai; 08 cek ikon final
└── assets/
    ├── ikon/             16 ikon UI SVG 24×24 (currentColor) + lapisan ikon aplikasi ic_launcher_* dan lisan-ikon-512.png
    ├── latar/            6 gambar latar layar depan per waktu (JPG 768×1344)
    ├── masjid/           (lama) siluet masjid vektor, tidak dipakai lagi
    ├── langit/           (lama) bulan dan matahari vektor, tidak dipakai lagi
    └── ornamen/          bingkai kepala surat, contoh An-Naba', ۞
```

## Keputusan yang sudah dikunci

- Tidak ada tombol profil.
- Font UI **Inter**. Font Qur'an **KFGQPC Uthmanic Script HAFS** untuk mockup dan overlay huruf awal. Render mushaf di aplikasi memakai **QCF V2** per halaman.
- Mushaf Madinah, rasm Utsmani, riwayat Hafs: 604 halaman, 15 baris, pemenggalan baris persis cetakan.
- Contoh mutasyabihat: At-Takatsur 3 (كَلَّا سَوۡفَ تَعۡلَمُونَ) vs An-Naba' 4 (كَلَّا سَيَعۡلَمُونَ).
- Petunjuk: 1 = huruf awal, 2 = kata penuh (+ suara qari), 3 = sisa ayat. Tidak ada "separuh kata".
- Koreksi suara memakai **rekaman qari per kata**, bukan TTS.
- Semua pengenalan suara berjalan **di perangkat**.

## Layar dan state (`screens/`)

| File | Isi |
| --- | --- |
| `01-onboarding-1-izin-mikrofon.png` | Izin mikrofon + janji privasi |
| `01-onboarding-2-unduh-model.png` | Unduh penyimak dan suara koreksi Juz 30, progres |
| `01-onboarding-2b-unduhan-terhenti.png` | Unduhan terputus, bisa dilanjutkan |
| `02-beranda-1-subuh.png` … `02-beranda-5-isya.png` | Beranda per waktu salat, latar gambar |
| `02-beranda-5b-isya-jadwal-kosong.png` | Beranda tanpa jadwal |
| `02-beranda-6-sepertiga-malam.png` | Beranda sepertiga malam terakhir |
| `03-pilih-rentang.png` | Sheet pilih rentang (Surat / Juz / Halaman) |
| `03-pilih-rentang-tidak-ditemukan.png` | Pencarian tidak ditemukan |
| `04-murojaah-1-siap.png` | Semua kata tersembunyi, mic idle |
| `04-murojaah-2-menyimak.png` | Mic aktif, kata terbuka, penanda posisi baca |
| `04-murojaah-2b-mengulang.png` | Penanda posisi mundur saat pengguna mengulang |
| `04-murojaah-3-ragu.png` | Kata ragu (garis bergelombang kuning) |
| `04-murojaah-4-salah.png` | Kata salah + chip harakat + kata terlewat |
| `04-murojaah-5-dikoreksi-sendiri.png` | Garis toska + toast |
| `04-murojaah-6-macet.png` | Petunjuk tingkat 1 (huruf awal) |
| `04-murojaah-7-pindah-ayat.png` | Banner mutasyabihat |
| `04-murojaah-8-koreksi-suara.png` | Kata sedang dikoreksi, mic dijeda |
| `04-murojaah-9-mikrofon-ditolak.png` | Izin mikrofon ditolak |
| `04-murojaah-android-360x800-mode-lancar.png` | Android, Mode Lancar, nomor ayat tampil |
| `05-ringkasan-sesi.png` | Skor, statistik, daftar kesalahan + tombol putar |
| `06-pengaturan-tampilan-penuh.png` | Pengaturan dalam satu tampilan panjang. Garis batas layar 844 tidak ikut diekspor: semua di bawah y = 844 di-scroll |

Semua layar murojaah memakai teks asli halaman 582 (awal An-Naba'). Halaman ini tidak memuat tanda waqaf atau sajdah, jadi keduanya tidak tampil di mockup. Di halaman lain, tanda itu bagian dari glyph QCF.

## Arah teks

**Mushaf RTL, UI LTR.** Ini aturan paling penting di paket ini.

1. Hanya kontainer mushaf yang RTL. Pasang arahnya lewat platform: `<div class="mushaf" dir="rtl">` (web), `Directionality(textDirection: TextDirection.rtl)` (Flutter), `LayoutDirection.Rtl` (Compose). Seluruh aplikasi tetap LTR karena UI berbahasa Indonesia.
2. **Jangan membalik urutan data kata.** Array kata tetap urut baca (kata pertama ayat di indeks 0). Arah RTL dari platform yang menaruh kata pertama di tepi kanan.
3. Hasil yang benar:
   - Kata pertama tiap baris di **tepi kanan**.
   - Tanda akhir ayat ۝ ada di **sebelah kiri** ayatnya.
   - Kata yang sudah dibaca ada di kanan, placeholder berikutnya di kiri.
   - Baris baru mulai lagi dari kanan.
   - Contoh baris pertama halaman 582, dibaca dari kanan: عَمَّ يَتَسَآءَلُونَ ۝ عَنِ ٱلنَّبَإِ ٱلۡعَظِيمِ ۝ ٱلَّذِي هُمۡ فِيهِ مُخۡتَلِفُونَ ۝
4. Baris rata penuh: `display: flex; justify-content: space-between` di dalam kontainer RTL. Dengan `dir="rtl"`, flex otomatis mulai dari kanan, jadi tidak perlu `row-reverse`.
5. Teks Arab di dalam UI LTR (chip, ringkasan, banner) dibungkus `<bdi>` atau `dir="rtl"` per potongan, supaya tanda baca dan panah tidak tertukar.
6. Ikon arah (`kembali`, `lanjut`) milik UI LTR. Jangan dicerminkan.
7. Di file desain, urutan layer tiap baris sudah dibalik karena auto-layout FigCraft tidak punya opsi RTL. Itu artefak alat desain, bukan petunjuk implementasi.

## Render mushaf

- Pakai font glyph **QCF V2** per halaman (`p1`…`p604`) dengan `code_v2` + `page_number` + `line_number` per kata. Jangan merender dengan font Unicode lalu membiarkan browser memenggal baris.
- Satu kata = satu elemen `<span class="word" data-word-id data-state>`. Kata tersembunyi tetap memakan lebar glyph aslinya (glyph transparan + bar), supaya baris tidak bergeser saat kata terbuka.
- Pisahkan teks tampilan (`code_v2`) dan teks untuk model (`text_uthmani`), dihubungkan oleh word id yang sama.
- Ukuran mockup: lebar mushaf 358, jarak baris 37, KFGQPC 19 px. 15 baris harus muat satu layar tanpa scroll. Sesuaikan ukuran glyph QCF supaya sama padatnya.
- Kepala surat: komponen berornamen (lihat `components.md` §3). Basmalah di baris tersendiri, kecuali At-Taubah.
- Nomor halaman di footer memakai angka Arab-Indik (٥٨٢).

## State kata

Nama state mengikuti brief Bagian 2. Gaya referensinya ada di `tokens.css` (`.word[data-state="…"]`).

| Event penyelaras | State | Tampilan singkat |
| --- | --- | --- |
| awal / belum dibaca | `hidden` | bar abu selebar kata |
| `word_confirmed` | `revealed` | teks terbuka |
| `word_suspect` | `suspect` | garis bawah bergelombang kuning. Hilang sendiri kalau ternyata benar |
| `word_error` | `error` | merah + latar merah 12% + chip |
| `word_skipped` | `skipped` | kotak putus-putus abu |
| `self_corrected` (≤ ~1,5 dtk) | `self_corrected` | garis bawah toska lurus + toast "Bagus, sudah dibenarkan" |
| `stall` | `hinted` | bar berpendar hijau + huruf awal |
| `correction_played` | `correcting` | kata menyala hijau + ikon speaker + gelombang suara, mic Dijeda |
| `repeated_after_correction` | `corrected_after_listen` | garis bawah toska titik-titik |

- Perubahan state langsung tampil, tanpa animasi masuk. Membuka kata ≤ 80 ms.
- Setiap state dibedakan oleh bentuk, bukan hanya warna (penting untuk buta warna).
- Kesalahan harakat ditandai di level kata, karena QCF menggambar satu kata sebagai satu glyph. Rincian harakat ada di chip: "تِ → seharusnya تَ (fathah)".
- Chip muncul di atas kata salah, dengan penunjuk segitiga ke tengah kata. Posisinya dihitung dari posisi kata di layar (ingat: kata bisa ada di sisi kiri karena RTL). Jaga chip tetap di dalam layar.

## Penanda posisi baca

Garis tipis abu terang `#C7C7CC` (1,5 px, ujung membulat, inset 3 px kiri-kanan, 2,5 px dari bawah kotak kata) di kata yang sedang dibaca.

- **Lapisan terpisah, bukan state kata.** Render sebagai satu elemen overlay (`.reading-position`) yang dipindah ke kata aktif, atau satu pseudo-elemen yang ikut kata aktif. State kata di bawahnya tetap apa adanya.
- Posisinya mengikuti posisi penyelaras (kata terakhir yang cocok), bukan kata terakhir yang terbuka.
- **Bisa mundur.** Kalau pengguna mengulang beberapa kata sebelumnya (ambil napas, mengingat), penanda pindah ke kata yang sedang diulang. Ini bukan kesalahan: tanpa warna merah atau kuning, tanpa chip, tanpa suara, tidak dicatat sebagai salah. Lihat `04-murojaah-2b-mengulang.png`.
- Bisa menempel di kata dengan state apa pun (misalnya `error` atau `self_corrected`). Di desain hanya ditunjukkan di kata `revealed`, karena satu varian komponen hanya bisa satu state.
- Pindah tanpa animasi geser yang panjang (paling lama 80 ms, sama dengan buka kata). Tanpa animasi kalau `prefers-reduced-motion`.
- Disembunyikan saat mic tidak aktif (state Siap, mic ditolak).

## Tingkat petunjuk

Dipicu hening > 3 detik di tengah ayat, atau tombol **Petunjuk**.

1. **Huruf awal**: kata berikutnya berstatus `hinted`, huruf awalnya tampil sebagai overlay teks Unicode (KFGQPC Uthmanic Script HAFS, dari `text_uthmani`) yang menempel di **sisi kanan** slot kata, karena itu awal kata dalam RTL. Huruf awal tidak bisa diambil dari glyph QCF. Label tombol jadi "Petunjuk 1/3".
2. **Kata penuh**: glyph QCF kata itu terbuka **dan** suara qari kata itu diputar.
3. **Sisa ayat**: sisa ayat terbuka.

Pemakaian petunjuk dicatat dan muncul di Ringkasan ("Petunjuk dipakai").

## Koreksi suara

Pengaturan "Koreksi suara": **Langsung** (default) / **Di akhir ayat** / **Mati**, plus volume.

- Hanya untuk kesalahan **terkonfirmasi** (`error`, `skipped`, lompat ayat). **Tidak pernah** untuk `suspect`.
- Langsung: begitu kesalahan terkonfirmasi, putar rekaman qari untuk kata yang benar. Kata terlewat: putar kata yang terlewat. Lompat ayat/mutasyabihat: putar 2–3 kata awal dari posisi yang seharusnya.
- Selama diputar:
  - Kata berstatus `correcting`, ikon speaker ada di sisi kanan kata.
  - Mic tampil **Dijeda** (cincin abu) dengan label "Dijeda sebentar".
  - Teks bantu: "Dengarkan, lalu ulangi dari kata ini."
- Frame mic tidak diumpankan ke penyelaras selama koreksi diputar + 150 ms.
- Kalau pengguna mengulang dengan benar → `corrected_after_listen`. Kalau terus membaca tanpa mengulang, jangan putar ulang koreksi. Kalau pengguna membaca sambil koreksi diputar, hentikan koreksi dengan fade-out 30 ms.
- Di akhir ayat: kumpulkan kesalahan, putar saat pengguna berhenti di akhir ayat. Mati: hanya tanda visual.

## Mode Ketat / Lancar dan nomor ayat

- **Ketat**: harakat ikut dinilai. Pengaturan "Sembunyikan nomor ayat saat murojaah" default **aktif**, jadi ۝ tampil tanpa angka (semua layar murojaah iPhone).
- **Lancar**: hanya kata yang dinilai. Nomor ayat tampil (layar Android).
- Toggle di kontrol bawah menampilkan mode aktif ("Mode Ketat" / "Mode Lancar").

## Interaksi lain

- **Tap area mushaf**: sembunyikan / tampilkan header dan kontrol bawah (seperti Quran.com).
- **Mic**: Idle, Aktif (menyimak, cincin berdenyut + level suara), Dijeda (koreksi diputar), Nonaktif (izin ditolak). Cincin berhenti berdenyut bila `prefers-reduced-motion`.
- **Pindah ayat (mutasyabihat)**: banner kuning gelap di atas mushaf, menutupi baris kepala surat dan basmalah selama tampil. Tombol "Kembali" mengembalikan posisi ke ayat yang seharusnya.
- **Ringkasan**: "Bacaanmu" memutar rekaman pengguna tepat di kata itu (buffer sesi disimpan lokal). "Yang benar" memutar suara qari. Daftar bisa di-scroll; tombol "Ulangi bagian yang salah" dan "Selesai" tetap di bawah.
- **Beranda**: latar gambar dan warna teks mengikuti waktu sekarang (token `beranda.*`). Pengaturan "Tema layar depan: tetap" mengunci satu varian. Lihat bagian "Latar layar depan per waktu".
- **Onboarding**: unduhan bisa dilanjutkan dari posisi terakhir bila terputus ("Terhenti di 52%"; angka 52% hanya contoh).

## Latar layar depan per waktu

Layar depan memakai 6 gambar ilustrasi dari `assets/latar/` sebagai latar penuh (`background-size: cover; background-position: center`). Selama gambar dimuat, pakai warna `beranda.*.fallback`.

| Waktu | Berlaku | Gambar | Tinta teks | Status bar |
| --- | --- | --- | --- | --- |
| Subuh | Subuh sampai terbit matahari | `beranda-1-subuh.jpg` | putih | terang |
| Zhuhur | Terbit matahari sampai Ashar (sebelum Zhuhur, pill menulis "Waktu Dhuha") | `beranda-2-zhuhur.jpg` | `#0E2A2A` | gelap |
| Ashar | Ashar sampai Maghrib | `beranda-3-ashar.jpg` | `#0F2A2C` | gelap |
| Maghrib | Maghrib sampai Isya | `beranda-4-maghrib.jpg` | `#3A1410` | gelap |
| Isya | Isya sampai awal sepertiga malam terakhir | `beranda-5-isya.jpg` | putih + bayangan judul | terang |
| Sepertiga malam | Awal sepertiga malam terakhir sampai Subuh | `beranda-6-sepertiga-malam.jpg` | `#140A2E` | gelap |

- Awal sepertiga malam terakhir = Maghrib + 2/3 × (Subuh esok − Maghrib). Hitung dari jadwal salat lokal yang sama dengan pill waktu.
- Ganti latar saat batas waktu terlewati selama layar terbuka (cek tiap menit, atau pasang timer ke batas berikutnya). Transisi silang 300 ms, tanpa transisi bila `prefers-reduced-motion`.
- Tanggal Hijriah ada di dalam **Pill tanggal** berlatar semi-transparan + blur, supaya tetap terbaca di atas bagian gambar yang terang (matahari Subuh, awan Isya).
- Judul di Isya memakai bayangan gelap tanpa offset (`--beranda-isya-title-shadow`) karena bulan sabit ada di belakang kata "murojaah". Jangan geser atau ubah gambarnya untuk mengakalinya.
- Kontras teks di atas tiap gambar sudah dihitung dari piksel gambar pada posisi teks (persentil 1–5 terburuk): semua teks ≥ 4,5:1, judul Isya hanya lolos dengan bayangannya. Kalau gambar diganti, hitung ulang.
- Gambar sumber 768×1344. Di layar 390×844 @3x gambar sedikit diperbesar; bila ada versi beresolusi lebih tinggi (≥ 1290×2796), ganti file dengan nama yang sama.
- `assets/masjid/` dan `assets/langit/` adalah aset latar versi lama (vektor). Tidak dipakai lagi; boleh dihapus.
- Di Android (Compose): simpan gambar di `res/drawable-nodpi/` dengan nama tanpa tanda hubung (mis. `beranda_subuh.jpg`), tampilkan dengan `Image(painterResource(...), contentScale = ContentScale.Crop, alignment = Alignment.Center, modifier = Modifier.fillMaxSize())` di lapisan paling bawah. Bayangan judul Isya: `TextStyle(shadow = Shadow(Color(0xB3020C1C), Offset.Zero, blurRadius = 12f))`. Compose hanya menerima satu bayangan per teks, jadi pakai blur 12 tanpa spread dan cek ulang keterbacaan "ah" di depan bulan. Pill tanggal: `Modifier.background(color, RoundedCornerShape(8.dp))`; efek blur latar boleh dilewati di Android < 12 karena warnanya sudah cukup pekat.

## Ikon aplikasi

Ikon memakai logo buatan pemilik proyek: bulan sabit emas yang ujung kanannya naik seperti huruf, kubah masjid toska, dan bintang delapan sudut, di atas navy. File asli raster 1254×1254 sudah ditelusuri ulang jadi vektor (selisih dengan aslinya ±200 piksel tepi dari 1,57 juta). Konsep kufi di `pratinjau-ikon/01–07` tidak dipakai.

| Warna | Hex | Dipakai di |
| --- | --- | --- |
| Navy latar | `#031833` | `ic_launcher_background`, splash, ikon 512 |
| Emas | `#F4C983` | bulan sabit, bintang |
| Toska | `#40B7B8` | kubah, titik di puncak kubah |

Navy ikon sengaja mengikuti logo (`#031833`), sedikit lebih gelap dari navy Isya di UI (`#0A1D38`). Emas dan toska hanya untuk ikon; jangan dijadikan token UI.

File di `assets/ikon/`:

| File | Ukuran | Isi |
| --- | --- | --- |
| `ic_launcher_foreground.svg` / `.png` | 432×432 (108 dp @xxxhdpi) | logo berwarna, latar transparan. Lingkaran terluar logo berjari-jari 126 px di tengah, di dalam zona aman 66 dp (r 132 px) |
| `ic_launcher_background.svg` / `.png` | 432×432 | navy `#031833` polos |
| `ic_launcher_monochrome.svg` / `.png` | 432×432 | bentuk yang sama, putih di atas transparan. Sistem yang mewarnai |
| `lisan-ikon-512.png` | 512×512 | ikon penuh tanpa mask, untuk README GitHub dan listing Play Store |

Penerapan di Android:

- Impor ketiga SVG lewat Android Studio (**New › Vector Asset › Local file**) ke `res/drawable/` dengan nama yang sama. Path memakai aturan isi even-odd; pastikan hasil XML-nya punya `android:fillType="evenOdd"`, kalau tidak lengkung jendela di bawah kubah tertutup.
- `res/mipmap-anydpi-v26/ic_launcher.xml` dan `ic_launcher_round.xml`:
  ```xml
  <adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
      <background android:drawable="@drawable/ic_launcher_background"/>
      <foreground android:drawable="@drawable/ic_launcher_foreground"/>
      <monochrome android:drawable="@drawable/ic_launcher_monochrome"/>
  </adaptive-icon>
  ```
  `ic_launcher_background` boleh diganti `@color/ic_launcher_bg` (`#031833`).
- minSdk di bawah 26: buat PNG mipmap lama dari `lisan-ikon-512.png` lewat **Image Asset** Android Studio.
- Splash Android 12+: `windowSplashScreenBackground` = `#031833`, `windowSplashScreenAnimatedIcon` = `@drawable/ic_launcher_foreground`. Logo muat di lingkaran splash karena diameter lingkaran terluarnya hanya 58% kanvas (batasnya 2/3).
- Cek mask bulat, squircle, kotak membulat, monochrome, dan ukuran 48/24 dp ada di `pratinjau-ikon/08-cek-ikon-final.png`. Di 24 dp titik di puncak kubah hilang dan jendela kubah tinggal garis; itu wajar dan tidak perlu versi kecil terpisah.

## Privasi (wajib)

Janji di onboarding, "Suara tidak dikirim ke mana pun", **hanya boleh tampil selama semua pengenalan suara berjalan di perangkat**. Jangan menambahkan fallback ke server tanpa persetujuan pemilik produk. Kalau suatu saat ada fallback server, teks onboarding wajib diubah dan fallback itu harus opt-in.

## Aksesibilitas

- Target sentuh minimal 44×44 (tab, tombol ikon, tombol putar, segmen sudah 44).
- Kontras, dihitung dari warna desain:

| Pasangan | Kontras |
| --- | --- |
| Teks mushaf `#ECE7DC` / `#000000` | 17,0:1 |
| Teks sekunder `#A1A1A6` / hitam | 8,2:1 |
| Teks redup `#8A8A8E` / hitam (header, nomor halaman) | 6,1:1 |
| Kata salah `#FF5A5F` di latar merah 12% | 6,2:1 |
| Label tombol `#04120C` / `#1FB57A` | 7,2:1 |
| "Yang benar" `#3DD68C` di latar aksen 12% | 8,5:1 |
| Chip "تِ" `#FF8A8E` / `#2A1215` | 7,8:1 |
| Banner `#FBE7B0` / `#3B2F0C` | 10,7:1 |
| Kartu aktif: judul / meta | 16,7:1 / 6,6:1 |
| Garis ragu `#F5C451` (non-teks) | 12,9:1 |
| Garis toska `#3DD6B5` (non-teks) | 11,5:1 |
| Garis posisi baca `#C7C7CC` (non-teks) | 12,5:1 |
| Bingkai terlewat `#5A5A5E` (non-teks) | 3,1:1 |

- Beri tiap kata `aria-label` berisi teks Unicode dan statusnya. Umumkan kesalahan lewat `aria-live="polite"` dengan jeda, supaya pembaca layar tidak membanjiri pengguna.

## Catatan untuk `DESIGN_GAPS.md`

- Brief meminta 8 state murojaah. Desain menambah **2b Mengulang** untuk menunjukkan penanda posisi mundur.
- Penanda posisi baca di desain hanya tampil di kata `revealed` (keterbatasan varian komponen). Di kode, ia lapisan di atas state apa pun.
- Loading model di layar murojaah, mode membaca (ayat terlihat), peta kelemahan, dan overlay debug latensi belum didesain.
- `Ikon/Profil` ada di file desain tapi tidak dipakai.
