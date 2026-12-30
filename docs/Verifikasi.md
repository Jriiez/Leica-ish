# Leica-ish v0.6.0 · Verifikasi

Paket Android `id.fajri.leicaglass.studio`, versionCode 6, minSdk 30, targetSdk 35. Pengujian dilakukan pada mesin build. Perangkat yang menjadi acuan uji lapangan adalah POCO F6 (24069PC21G).

## Hasil otomatis

| Pemeriksaan | Hasil |
|---|---|
| Build Android | Kedua APK berhasil dibangun dengan Gradle 8.9 dan JDK 17. Android Lint tidak menemukan masalah. Release diperkecil dengan R8. |
| Logika kamera | 63 tes JVM lulus, termasuk cache, pemilihan fps, pengembalian format, jam presentasi lintas sensor dan interpolasi zoom. |
| Antarmuka | 5 tes Robolectric API 34 lulus dengan kamera simulasi. Pengujian antarmuka terpisah dari pengujian OpenGL. |
| OpenGL ES | Enam shader diuji di Mesa. Perbandingan sumber OES dan foto lulus untuk 64 kombinasi orientasi, cermin dan crop. Transisi encoder diuji pada lima titik. |
| Noise sintetis | Simpangan baku selisih kanal merah dan biru turun dari 20,781 ke 7,817 pada sampel sintetis dengan tepi kontras. Hasil sensor asli dapat berbeda. |
| Rust dan JNI | 3 tes Rust lulus termasuk data UV berselang-seling, padding dan batas buffer. Empat ABI memiliki simbol JNI yang sesuai. |
| Paket dan sertifikat | Kedua APK lolos verifikasi tanda tangan dan alignment 16 KB. Identitas paket dan sertifikat uji cocok dengan Debug v0.5.0. |
| Integritas APK | Isi enam shader dan empat pustaka JNI cocok dengan salinan proyek untuk kedua APK. |
| Web | Chromium melalui HTTP lokal, dari 320 hingga 1360 piksel. Tautan antarhalaman, tema persisten, tab, menu ponsel, pencarian kode, WebGL 2, unggahan foto lokal, perbandingan, reset dan tampilan cadangan tanpa WebGL 2 lulus. |

## Setelan kamera dalam simulasi

Gambar di bawah diambil langsung dari pengujian Compose dengan Robolectric. Nama model dan pilihan format mencerminkan perangkat uji simulasi.

| Foto | Video | Umum |
|:---:|:---:|:---:|
| ![Tab Foto](ui/Foto.png) | ![Tab Video](ui/Video.png) | ![Tab Umum](ui/Umum.png) |

## Integritas

Sertifikat uji SHA-256 `08b2d525c082fc58708a38625d16ada92132fedc1ac4ca871ec00cda76cf45ac`. Kedua APK ditandatangani untuk pengujian. Gunakan kunci terpisah untuk distribusi produksi dan simpan kunci privat di luar repositori.

| APK | Byte | SHA-256 |
|---|---:|---|
| Leica-ish-v0.6.0-release.apk | 3705656 | `70ab3e781190cd59f641d6b61b070c6f58f070c3aa3b0181e2499a9dc9c0b482` |
| Leica-ish-v0.6.0-debug.apk | 25032145 | `f2ddf3162dd8e8650c6a59a70a45ffd56ffd73eafa78e5e92ae0fe6fa116e50b` |

## Urutan uji yang disarankan untuk POCO F6

Uji di ruangan terang dahulu. Gunakan posisi tetap dan subjek bertekstur. Periksa juga hasil dengan cahaya redup.

1. Buka aplikasi setelah instalasi. Periksa urutan ultra lebar di Camera Info / Debug, lalu buka kembali untuk melihat status cache. Coba **Pindai ulang**. Bandingkan bidang pandang serta bagian gelap pada pratinjau dan foto.
2. Di tempat terang, nonaktifkan laju otomatis. Uji HD 60 dan 4K 60 yang tersedia. Periksa laju sensor di laporan dan waktu antarframe MP4. Sebelum merekam, beralih ke 0,6× lalu 1× untuk memeriksa penyesuaian dan pemulihan format.
3. Pilih HD 30 fps, 16:9, SDR. Rekam 20 detik sambil berganti 1× → 0,6× → 1×, lalu ulangi dari 0,6×. Periksa jumlah berkas, ketepatan audio, bidang pandang, jeda, orientasi dan riwayat sensor.
4. Ketuk 1× → 5× → 1× beberapa kali dan periksa langkah zoom dalam video. Untuk uji 60 fps, salin hasil ke komputer dan jalankan `python3 tools/inspect_clip.py contoh.mp4 --fps 60`. Untuk perpindahan ID pada HD 30, gunakan `--fps 30` dan lihat videonya juga. Interval MP4 yang teratur dapat mencakup gambar yang ditahan selama kamera berganti.
5. Uji panel FORMAT, Camera Info / Debug dan kapsul mode di atas latar terang dan gelap. Bandingkan Liquid Glass dengan Biasa. Periksa bahwa efek kaca tidak terlihat di foto atau video.
6. Jika opsi 0,6× atau 60 fps tidak tersedia, simpan informasi ID, format, jalur kamera dan laju sensor di Camera Info / Debug untuk dibandingkan antarversi ROM. Kemampuan kamera bawaan dapat berbeda dari kemampuan yang dilaporkan ke aplikasi Camera2.

## Pemeriksaan yang memerlukan ponsel

Tidak ada perangkat fisik terhubung. Hasil tes di atas tidak mengukur waktu buka kamera, RAM nyata, kelancaran rekaman, akurasi warna sensor, keberhasilan sesi HDR atau stabilisasi perangkat. Jalankan juga matriks di [panduan](Panduan.md).

1. Pasang satu APK di atas instalasi 0.5.0 dengan sertifikat yang sama. Periksa pemulihan setelan, izin dan gambar terakhir. Pastikan menolak GPS dan mikrofon tidak menghalangi foto atau video senyap.
2. Ambil gambar kartu warna dari titik yang sama menggunakan ketiga profil pada 0%, 50% dan 100%. Periksa TONA, kehangatan, tepi dan detail. Bandingkan JPEG dengan HEIF bila tersedia, kemudian klip SDR. Matikan Live, RAW dan resolusi sensor penuh untuk jalur HEIF.
3. Periksa AF pada wajah bergerak dan kunci manual. Uji rasio, pencerminan depan, posisi watermark dan rotasi. Ketuk 1× lalu 5× dan seret kembali, termasuk melintasi batas ultra lebar saat merekam jika sesi mendukungnya.
4. Rekam HD 30, HD 60 dan UHD yang tersedia dalam H.264 dan HEVC. Uji AOD saat kamera tetap di depan selama lebih dari tiga menit. Periksa penanda di pemutar berfitur bab dan jalankan `ffprobe -show_chapters klip.mp4`.
5. Uji SLO-MO di lensa 60 fps, keluaran setengah kecepatan tanpa audio. Untuk HDR10+ periksa lensa belakang Android 13+ dengan profil HEVC 10-bit yang cocok. Verifikasi metadata HDR di file dan periksa perilaku jika firmware menolak konfigurasi. Pratinjau SDR tidak mereproduksi rentang cahaya HDR saat jalur ini aktif.

