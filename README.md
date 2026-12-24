# reeloff-admin

APK Admin ReelOFF (private). APK dibangun GitHub Actions dan terbit di halaman Releases.
Ikon disalin dari repo `cafeisekai/ReelOff` saat build.

## Foto kreator

Tab **File** → ikon orang di bilah atas → layar **Kreator**.

- Ketuk kreator: pilih gambar, potong persegi, lihat hasilnya, lalu **Simpan**.
- Tahan kreator yang sudah punya foto untuk menghapusnya.
- Foto dikecilkan menjadi JPEG 256×256 di bawah 48.000 byte. Batas ini lebih ketat daripada batas server (60 KB) supaya cadangan D1 tetap bisa dipulihkan.
- Selama pemilih gambar terbuka aplikasi tidak mengunci diri. Lebih dari 2 menit di sana = terkunci lagi.
- Foto muncul di ReelOFF setelah disegarkan. Server harus sudah memakai `migrations/0002_avatar.sql`.
