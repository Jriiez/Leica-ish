# Leica-ish · v0.6.0

Kamera Android dengan Kotlin, Jetpack Compose, Camera2 dan OpenGL ES 3.0. Aplikasi memakai ID `id.fajri.leicaglass.studio`, versi 6, dan tetap membaca preferensi 0.5.0. Proyek independen tanpa afiliasi resmi dengan Leica atau produsen ponsel.

## Mulai memotret

1. Pilih satu APK untuk Android 11 ke atas. Versi **release** uji diperkecil dengan R8. Versi **debug** memudahkan diagnosis. Keduanya memakai kunci uji yang sama dengan APK 0.5.0 dari proyek ini.
2. Izinkan kamera. Di Foto, buka menu enam titik → **SETELAN**. Di Video, buka menu yang sama lalu ketuk ikon roda gigi. Izin mikrofon dan lokasi bersifat opsional.
3. Ketuk ikon kartu di bagian atas Foto, lalu geser pratinjau untuk memilih gaya. Atur **TONA** dan **KEHANGATAN**. Ikon penggeser di kanan mengatur intensitas, vignette, dan detail lain. Pilih **FILTER** untuk mengganti profil warna.
4. Tahan atau geser deret zoom untuk membuka dial. Geser kapsul mode di bawah rana untuk memperluas pilihan. Ketuk thumbnail untuk membuka galeri perangkat. Hasil disimpan ke `DCIM/Leica-ish`.
5. Di Video, ketuk lencana resolusi dan fps untuk memilih format. Buka **Lanjutan** untuk rasio, LUT dan LOG. Lihat dukungan lensa di **Setelan kamera → Umum → Camera Info / Debug**.

## Yang berubah di v0.6.0

- Aplikasi mencari lensa ultra lebar setelah izin kamera diberikan. Hasil disimpan per perangkat dan firmware. Buka Camera Info / Debug untuk memindai ulang. Tombol mengikuti kemampuan yang dilaporkan Camera2.
- Untuk menguji perpindahan kamera terpisah dalam satu MP4, pilih **HD 1080p, 30 fps, 16:9, SDR** pada perangkat yang mendukungnya. Frame terakhir dapat terlihat sesaat saat sumber berganti. Zoom pada kamera logis tetap menggunakan sesi yang sama.
- Pilihan HD 60 dan 4K 60 mengikuti kombinasi ukuran, laju sensor, kemampuan encoder dan hasil pengukuran. Bila lensa ultra lebar terbatas pada 30 fps, format sementara memprioritaskan HD 30 sebelum merekam. Kembali ke 1× untuk memulihkan pilihan awal.
- Ultra lebar mengutamakan resolusi sumber dan pengurangan bintik warna. Zoom preset menggunakan kurva logaritmik 250–350 ms. Liquid Glass memadukan blur Gaussian, pembiasan dan kilau lengkung dengan lapisan gelap adaptif.

## GitHub Pages

1. Letakkan [halaman unduhan](index.html) dan [panduan](panduan.html) berdampingan di akar repositori `Jriiez/Leica-ish`. Pilih folder root sebagai sumber GitHub Pages. CSS, ikon, gambar dan kode JavaScript sudah tertanam.
2. Terbitkan kedua APK dengan nama persis seperti di [tabel integritas](docs/Verifikasi.md) dalam GitHub Release bertag `v0.6.0` agar URL unduhan aktif. Berkas produksi yang ditandatangani ulang memerlukan pembaruan ukuran dan SHA-256.
3. Uji secara lokal lewat `python3 -m http.server 8000 --bind 127.0.0.1`. Buka `http://127.0.0.1:8000/`. Tema disimpan per situs. Laboratorium Visual memakai WebGL 2 dan memproses foto di perangkat pengunjung.

## Pengembangan

Buka folder yang memuat `settings.gradle.kts` di Android Studio. Gunakan JDK 17, SDK Android 35 dan Build Tools 35.0.0. Gradle Wrapper memakai Gradle 8.9. Windows dapat memakai `gradlew.bat`.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :app:assembleRelease
python3 tools/check_gles.py
python3 tools/inspect_clip.py contoh.mp4 --fps 60
```

Build release biasa tidak ditandatangani. Tambahkan `-PsignForQa=true` untuk pengujian lokal dengan sertifikat debug. Gradle memakai keystore lokal atau berkas dari `LEICA_ISH_DEBUG_STORE` dengan pengaturan debug standar Android. Kunci privat tidak ada dalam proyek. Build dengan kunci berbeda tidak dapat memperbarui instalasi lama secara langsung.

## Rust

APK menyertakan `libishplanes.so` untuk arm64-v8a, armeabi-v7a, x86_64 dan x86. Gradle dapat membangun APK dengan pustaka bawaan tanpa NDK. Untuk membuat ulang, ikuti [petunjuk modul Rust](rust/README.md).

Lihat [panduan teknis](docs/Panduan.md), [hasil verifikasi](docs/Verifikasi.md) dan [tes UI terisolasi](tools/ui/README.md).
