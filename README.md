# Leica-ish · v0.7.0

Kamera Android independen yang dibangun dengan Kotlin, Jetpack Compose, Camera2, OpenGL ES 3.0 serta Vulkan 1.3 melalui Rust/JNI dan NDK. Versi 0.7.0 memakai ID `id.jristudio.leicaish` dan kode versi 7. Proyek ini tidak berafiliasi dengan Leica atau produsen ponsel.

**Instalasi terpisah.** Versi lama dapat tetap terpasang. Berikan kembali izin, sesuaikan preferensi dan impor ulang LUT. Hasil kamera lama tetap berada di galeri.

## Mulai memotret

1. Pilih salah satu APK uji untuk Android 11 ke atas. Release diperkecil dengan R8. Debug memudahkan diagnosis. Keduanya ditandatangani dengan sertifikat pengujian.
2. Izinkan kamera. Di Foto, buka menu enam titik → **SETELAN**. Di Video, buka menu yang sama lalu ketuk ikon roda gigi. Izin mikrofon dan lokasi bersifat opsional.
3. Ketuk lencana warna untuk beralih antara **LEICA AUTH**, **LEICA VIBR** dan **STYLE ORIG**. Pilih **FILTER** untuk profil hitam putih. Di panel **GAYA**, geser pratinjau dan sesuaikan **TONA** serta **KEHANGATAN**.
4. Tahan atau geser deret zoom untuk membuka dial. Geser kapsul mode di bawah rana untuk memperluas pilihan. Ketuk thumbnail untuk membuka galeri perangkat. Hasil disimpan ke `DCIM/Leica-ish`.
5. Di Video, ketuk lencana resolusi dan fps untuk memilih format. Buka **Lanjutan** untuk rasio, LUT dan LOG. Lihat dukungan lensa di **Setelan kamera → Umum → Camera Info / Debug**.

## Yang berubah di v0.7.0

- Pilihan HD 60 dan 4K 60 mengikuti bukti kamera serta encoder per ukuran. AE tetap `[60, 60]` diprioritaskan bila tersedia. Pembacaan lambat tidak menghapus pilihan 60 fps. Bandingkan target dengan pengukuran sensor di Format dan timestamp MP4.
- Kamera logis diprioritaskan. Untuk kamera terpisah, uji perpindahan dua arah di **HD 1080p, 30 fps, 16:9, SDR**. Encoder dan audio tetap berjalan saat sumber berganti. GPU menahan frame lama dengan blur dan sedikit pembesaran, lalu membaurkan gambar baru selama 145 ms. Perangkat dapat menolak akses kamera tambahan.
- Cubit layar, ketuk preset atau geser dial. Pengendali menyimpan satu target terbaru dan mengatur pengiriman sesuai ritme kamera. Haptik hanya bekerja pada Android 12 ke atas dengan dukungan kedua primitif dan izin setelan sistem.
- Lihat **Backend** di **Camera Info / Debug**. Vulkan 1.3 memproses warna langsung dan video SDR bila perangkat mendukung berbagi buffer dan sinkronisasi. OpenGL ES menangani masukan kamera, komposisi panel, penyajian EGL, LUT pengguna dan ekspor foto. OpenGL ES juga memproses warna ketika Vulkan tidak tersedia. Liquid Glass memakai satu konversi sumbu Y agar latar tegak.

## GitHub Pages

1. Letakkan [halaman unduhan](index.html) dan [panduan](panduan.html) berdampingan di akar repositori `Jriiez/Leica-ish`. Pilih folder root sebagai sumber GitHub Pages. CSS, ikon, gambar dan kode JavaScript sudah tertanam.
2. Terbitkan kedua APK dengan nama persis seperti di [tabel integritas](docs/Verifikasi.md) dalam GitHub Release bertag `v0.7.0` agar URL unduhan aktif. Berkas produksi yang ditandatangani ulang memerlukan pembaruan ukuran dan SHA-256.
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
