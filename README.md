# HRJ Link - aplikasi HP untuk Dashboard HRJ

Membaca dari HP lalu mengirim otomatis ke dashboard lewat BLE ("HRJ Dashboard"):
- Google Maps  : arah belok, jarak, petunjuk, ETA
- Musik        : judul, artis, status play/pause (tombol prev/play/next di layar dashboard berfungsi)
- Telepon      : nama penelepon, terima / tolak dari layar dashboard
- Notifikasi   : WhatsApp, SMS, dan aplikasi lain
- Jam          : jam HP dikirim saat tersambung (karena GPS dimatikan)

## Cara membangun APK (tanpa Android Studio)
1. Buka github.com > New repository > nama `HRJ-Link` > Create.
2. Di halaman repo: Add file > Upload files. Seret SEMUA isi folder ini (termasuk folder `.github`
   dan `app`) lalu Commit changes.
   Jika folder `.github` tidak ikut terunggah: Add file > Create new file, ketik nama
   `.github/workflows/build.yml`, lalu tempel isi berkas itu.
3. Buka tab **Actions**. Build jalan sendiri, tunggu sekitar 5-10 menit sampai hijau.
   Jika merah, buka langkah yang gagal dan kirim tulisan error-nya.
4. Di halaman repo, kolom kanan **Releases** > build terbaru > unduh `app-debug.apk` di HP.
5. Pasang APK (izinkan "pasang dari sumber tidak dikenal" bila diminta).

## Pemakaian pertama di HP
1. Buka HRJ Link. Tekan tombol 1 (izin), izinkan semuanya.
2. Tombol 2: nyalakan HRJ Link di "Akses notifikasi".
   Android 13 ke atas bisa memblokirnya: Setelan > Aplikasi > HRJ Link > titik tiga di kanan atas >
   **Izinkan setelan terbatas**, lalu ulangi tombol 2.
3. Tombol "Atur hemat baterai": pilih HRJ Link > Tanpa pembatasan (agar tidak dimatikan di latar belakang).
4. Nyalakan dashboard, tekan tombol 3. Status berubah ke "Terhubung ke dashboard".
   Setelah itu aplikasi jalan sendiri (juga setelah HP restart).

## Penting
- Tutup halaman web lama saat memakai aplikasi ini (dashboard hanya melayani satu koneksi HP).
- Format notifikasi Google Maps berbeda antar versi. Di layar aplikasi ada log baris `MAPS judul=... teks=...`.
  Jika arah/jarak di dashboard salah, kirim isi log itu agar penguraiannya disesuaikan.
- Aplikasi tidak memerlukan internet.
