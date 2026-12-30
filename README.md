# Leica-ish · v0.4.0

Aplikasi kamera Android dengan Kotlin, Jetpack Compose, Camera2 dan OpenGL ES 3.0. Versi debug ini memakai ID `id.fajri.leicaglass.studio` dan `versionCode 4` untuk melanjutkan pemasangan v0.3.0. Nama paket kode dan kunci preferensi lama dipertahankan agar pengaturan tetap terbaca.

## Coba di perangkat

1. Instal `Leica-ish-v0.4.0-debug.apk` pada Android 11 atau lebih baru. Perangkat memerlukan kamera yang dapat diakses lewat Camera2 dan GPU ES 3.0 yang mendukung tekstur eksternal.
2. Izinkan kamera. Untuk video bersuara, buka menu titik, pilih **PENGATURAN**, lalu aktifkan mikrofon.
3. Buka **Camera Info / Debug** untuk melihat ID kamera, zoom dalam rekaman, resolusi, stabilisasi, ruang warna, dan hasil terakhir.
4. Pada **VIDEO**, tekan angka untuk berpindah zoom atau tahan dan seret dial. Pada **MALAM**, tahan ponsel hingga hitungan selesai. Hasil masuk ke `DCIM/Leica-ish`.

## Proyek

Buka direktori yang memuat `settings.gradle.kts` di Android Studio. Gunakan JDK 17, Android SDK 35 dan Build Tools 35.0.0. Gradle Wrapper mengunduh Gradle 8.9. Build lokal menggunakan sertifikat debug lokal, kecuali `LEICA_ISH_DEBUG_STORE` menunjuk ke berkas kunci debug yang sesuai dengan alias dan sandi standar debug Android. Kunci privat tidak disertakan.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
python3 tools/check_gles.py
python3 tools/inspect_clip.py contoh.mp4 --fps 60
```

Windows dapat memakai `gradlew.bat`. Pengujian shader memerlukan Mesa EGL/GLES di Linux. Pemeriksaan video memerlukan `ffprobe`.

Baca [panduan teknis](docs/Panduan.md) dan [hasil verifikasi](docs/Verifikasi.md) untuk batas tiap fitur dan prosedur pengujian fisik. Aplikasi ini merupakan proyek independen.
