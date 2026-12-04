# HRJ Link - aplikasi HP untuk Dashboard HRJ

Membaca dari HP lalu mengirim otomatis ke dashboard lewat BLE ("HRJ Dashboard"):
- Google Maps  : arah belok, jarak, petunjuk, ETA
- Musik        : judul, artis, status play/pause (tombol prev/play/next di layar dashboard berfungsi)
- Telepon      : nama penelepon, terima / tolak dari layar dashboard
- Notifikasi   : WhatsApp, SMS, dan aplikasi lain
- Jam          : jam HP dikirim saat tersambung (karena GPS dimatikan)

## Cara membangun APK (tanpa Android Studio)
1. Ekstrak ZIP ini terlebih dahulu.
2. Unggah **seluruh isi folder hasil ekstrak** ke root repository `HRJ-Link`, bukan folder pembungkus `HRJ-Link`.
3. Pastikan di halaman utama repository terlihat folder `app` dan `.github`, serta file `settings.gradle.kts`.
4. Commit changes. Buka tab **Actions**; workflow akan berjalan otomatis.
5. Jika berhasil, unduh `app-debug.apk` dari Artifacts atau bagian Releases.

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
