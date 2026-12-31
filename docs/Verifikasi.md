# Verifikasi Leica-ish v0.8.0

## Paket uji

ID `id.jristudio.leicaish`, versionCode 8, Android 11 (API 30) atau lebih baru, target 35. Pilih satu varian. Keduanya memiliki tanda tangan v2 dengan sertifikat QA yang sama dengan artefak uji v0.7.0.

| APK | Ukuran | Bita | SHA-256 |
|---|---:|---:|---|
| Leica-ish-v0.8.0-release.apk | 3,89 MB | 3887189 | `21f43197d858e93bc9070bb2ece5ac472dbc9e24602ccd3476620e2395fe9d84` |
| Leica-ish-v0.8.0-debug.apk | 26,16 MB | 26155339 | `9965c768a1f6706e436b2d4b2473b36827377e1b632c1d79a812df43349e76f3` |

SHA-256 sertifikat uji adalah `08b2d525c082fc58708a38625d16ada92132fedc1ac4ca871ec00cda76cf45ac`. Untuk distribusi produksi, gunakan kunci rilis pribadi dan hitung ulang ukuran serta checksum. Rilis yang ditandatangani dengan kunci lain tidak bisa menggantikan APK uji secara langsung.

## Hasil di lingkungan build

- Gradle 8.9, JDK 17, Android SDK 35. Release memakai R8 dan penyusutan sumber daya. Lint Debug bersih. Pemeriksaan vital Release lulus.
- 80 uji JVM lulus, termasuk pemilihan rute 60 fps, kompensasi cahaya, keputusan perangkat, rentang LIVE, serta waktu rana di XMP.
- 6 uji terisolasi pada Robolectric API 34 lulus. Pengujian mencakup mode potret dan lanskap, pengaturan dan gestur, penyimpanan preferensi, galeri, izin, dan 14 watermark pada empat rotasi. Kamera fisik dan permukaan GPU diisolasi.
- OpenGL ES pada Mesa menggunakan citra sintetis. Uji meliputi orientasi, batas bidang kamera, pola garis di dasar panel, mode Buram dan Liquid Glass, penggabungan foto, warna dan transisi sumber.
- `apksigner verify`, `aapt dump badging`, `zipalign -c -P 16 4` dan pemeriksaan arsip lulus. Ketujuh shader GLSL dan pustaka JNI untuk arm64-v8a, armeabi-v7a, x86 dan x86_64 sama dengan berkas dalam proyek. Modul Rust dan SPIR-V bawaan v0.7.0 digunakan kembali. Kompositor kaca bersama berjalan pada GLES termasuk saat jalur warna Vulkan digunakan.

## Pemeriksaan perangkat yang masih diperlukan

Belum ada pengukuran dari POCO F6 atau Pixel 7 untuk build ini. Hasil simulasi tidak membuktikan performa sensor, enkoder, haptik, optik, pemutaran galeri, daya atau suhu.

1. Rekam pola bergerak pada 1080p dan 4K selama satu menit di cahaya terang, redup lalu terang. Pilih 60 fps jika tersedia. Bandingkan label target, hasil sensor di FORMAT dan `python3 tools/inspect_clip.py klip.mp4 --fps 60`.
2. Di 1080p 30 fps SDR, uji pergantian lensa dua arah jika tersedia. Pada ponsel tanpa ultra-wide atau stabilisasi, pastikan kontrol yang tidak didukung tidak aktif.
3. Buka panel di depan pola vertikal terang. Periksa orientasi, latar di luar batas kamera dan keterbacaan kontrol saat menggeser tint.
4. Uji LIVE pada 1,5 dan 3 detik, segera setelah dinyalakan dan setelah menunggu 2 detik. Putar pada galeri yang mendukung Motion Photo. Uji stabilisasi yang tersedia.
5. Periksa hasil watermark secara tegak dan melintang. Coba template lokasi saat Info lokasi mati, kemudian dengan izin aktif di tempat yang aman untuk dibagikan.
