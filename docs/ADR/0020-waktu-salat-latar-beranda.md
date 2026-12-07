# ADR 0020 · Waktu salat offline dan latar Beranda per waktu

- Status: diterima (2026-12-08)

## Keputusan

1. **Waktu salat dihitung di HP**, tanpa izin lokasi dan tanpa internet.
   - Pustaka: adhan2 0.0.5 (Batoul Apps, MIT, Kotlin Multiplatform). Versi lebih baru butuh Kotlin 2.2/2.4.
   - Metode Kemenag RI: Subuh 20° di bawah ufuk, Isya 18°, Ashar Syafi'i (bayangan 1×), ihtiyath +2 menit (terbit
     −2 menit). Jakarta 8 Des 2026: Subuh 04:07, Terbit 05:28, Zhuhur 11:46, Ashar 15:13, Maghrib 18:01, Isya 19:17.
   - Lokasi = kota pilihan pengguna (`KOTA`, 46 kota, WIB/WITA/WIT). Dipilih di onboarding (langkah "Menyiapkan
     penyimak", sambil menunggu) dan di Pengaturan. Default Jakarta.
2. **Enam periode latar** (design/HANDOFF.md):
   - Subuh → terbit: Subuh;
   - terbit → Ashar: Zhuhur (pill "Waktu Dhuha" sebelum Zhuhur);
   - Ashar → Maghrib: Ashar;
   - Maghrib → Isya: Maghrib;
   - Isya → awal sepertiga malam terakhir: Isya;
   - sepertiga malam terakhir → Subuh. Awalnya = Maghrib + 2/3 × (Subuh esok − Maghrib); lewat tengah malam, yang
     dipakai Maghrib kemarin.

   Periode dicek tiap menit. Saat berganti, latar dipudar silang 300 ms, tanpa animasi bila animasi sistem mati.
   "Tema layar depan ikuti waktu salat" mati = mengunci varian saat itu.
3. **Gambar:**
   - `androidApp/src/main/res/drawable-nodpi/beranda_*.jpg`, JPEG kualitas 90 progresif (498 KB dari 1112 KB), tampil
     `ContentScale.Crop` di tengah.
   - Warna fallback periode menjadi lapisan dasar.
   - Kode bersama memanggilnya lewat `AppDeps.latar`.
   - Warna teks, pill, streak, pill tanggal, dan ikon status bar mengikuti token `beranda.*`. Judul Isya diberi
     bayangan gelap tanpa offset, blur 12.
   - Aset vektor langit/masjid lama dihapus.
4. **Sapaan:** nama opsional (onboarding + Pengaturan), maksimal 30 huruf. Kosong → "Assalamu'alaikum".

## Batasan

- Kota di luar daftar: pilih kota terdekat. Belum ada isian koordinat manual.
- Penanggalan Hijriah masih aritmetis (bisa beda 1–2 hari dari ketetapan).
- Blur latar di belakang pill dan sheet tidak dipakai.
