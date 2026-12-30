# Leica-ish v0.7.0 · Verifikasi

## Identitas dan pemasangan

- ID, namespace dan JNI memakai `id.jristudio.leicaish`. Kode versi 7, nama versi 0.7.0, SDK minimum 30, target 35.
- Android memasang versi ini terpisah dari versi lama. Izin, setelan aplikasi serta LUT pribadi tidak berpindah otomatis. Berkas media di galeri tetap dapat digunakan.
- Kedua APK ditandatangani untuk pengujian dengan sertifikat SHA-256 `08b2d525c082fc58708a38625d16ada92132fedc1ac4ca871ec00cda76cf45ac`. Arsip tidak memuat kunci privat. Siapkan kunci sendiri untuk distribusi produksi. Untuk memperbarui instalasi dibutuhkan penanda tangan yang sesuai.

| Berkas | Byte | SHA-256 |
|---|---:|---|
| `Leica-ish-v0.7.0-release.apk` | 3.854.173 | `87faa498f52cfb3eccba23eae4233a96a7705558ca188f65c8a312853f036632` |
| `Leica-ish-v0.7.0-debug.apk` | 25.464.519 | `d1a31fa2b4904f3236805b31d44706fc3371e81460df7008f15d8f90388093ac` |

Angka di tabel berlaku untuk biner yang disertakan. Build ulang dengan lingkungan atau penanda tangan lain akan menghasilkan checksum berbeda.

## Pengujian yang dijalankan

| Lapisan | Hasil |
|---|---|
| Gradle 8.9 dan JDK 17 | Debug dan Release R8 berhasil. Lint Debug tanpa temuan. |
| Paket APK | `aapt` memeriksa label, ID dan versi. `apksigner verify` berhasil untuk keduanya, termasuk tanda tangan v2. `zipalign -c -P 16 4` berhasil. |
| JVM | 72 uji lulus. Termasuk pemilihan AE, lonjakan waktu saat awal, sumber HD dua arah, haptik, profil warna, antrean target dan penjadwalan 24/30/60 fps terhadap 60/90/120 Hz. |
| Compose | 5 uji Robolectric API 34 terisolasi lulus. Ketukan lencana, menu dan tata letak diuji dalam simulasi. Kamera dan lapisan GPU diganti untuk uji UI ini. |
| Rust dan JNI | 5 uji Rust lulus. Empat ABI memuat fungsi JNI dan kedua shader SPIR-V. Biner pustaka di dalam APK cocok dengan pustaka proyek. Segmen LOAD ELF selaras 16 KiB. |
| Vulkan | SwiftShader Vulkan 1.3, 45 render pada 96 × 54 dan 45 pada 54 × 96. Pola asimetris, empat profil, tiga pilihan LUT bawaan, mode film dan ultra-wide. Pengujian memakai buffer komputer. |
| OpenGL ES | Mesa llvmpipe, tautan OES dan 2D, 64 kombinasi orientasi, pencerminan dan crop. Pola gradasi panel bawah, sumber terakhir yang ditahan, blur dan pembauran frame lulus. |
| MP4 | Alat `inspect_clip.py` membedakan sampel sintetis 30 fps dan 60 fps lewat timestamp. |
| Web | Chromium dengan WebGL 2 lewat HTTP lokal pada 320, 390, 768 dan 1360 piksel. Tema, navigasi, tiga tab, pengaturan lab, bandingkan, reset, pencarian dan 78 salinan kode diperiksa. |

## Uji lapangan yang masih diperlukan

POCO F6 (24069PC21G) dan Google Pixel 7 belum terhubung ke lingkungan pengujian. Ulangi langkah berikut untuk setiap perangkat dan versi firmware. Catat **Camera Info / Debug** serta format yang dipilih.

1. Di VIDEO, mulai dari 1×. Periksa ketersediaan HD 60 dan 4K 60. Untuk setiap format yang tersedia, rekam selama satu menit, bergerak dari terang ke redup lalu kembali ke terang. Ulangi dengan laju otomatis aktif dan nonaktif. Pastikan 60 tetap dipilih. Bandingkan rentang AE dan laju sensor dengan waktu antarframe MP4.
2. Di HD 30 fps, 16:9, SDR, aktifkan mikrofon dan rekam 20 detik. Pindah 1× → ultra-wide → 1× beberapa kali. Ulangi mulai dari ultra-wide. Periksa satu berkas, suara, perubahan sudut pandang dan jeda pada tiap pergantian. Gambar yang ditahan oleh GPU dapat menjaga timestamp walau sensor belum mengirim gambar baru.
3. Ketuk 1× → 5× → 1×, cubit layar dan geser dial. Periksa transisi pada 60 Hz dan laju layar tertinggi. Pastikan zoom senyap saat haptik sistem mati dan pada perangkat tanpa kedua primitif.
4. Arahkan kamera ke objek asimetris. Buka Lainnya dan Format dalam potret dan lanskap. Periksa posisi warna dan huruf di panel bawah. Uji ketiga profil cepat, B&W lewat Filter, LUT bawaan dan impor LUT 3D.
5. Periksa Backend pada jalur warna biasa dan saat mengaktifkan LUT impor. Bandingkan gambar, frame terlewat, suhu dan daya pada pencahayaan, codec, durasi dan resolusi yang sama. Perlu pengujian nyata atas pertukaran AHardwareBuffer, fence Android, kamera, video, audio dan haptik.

```sh
adb shell am start -n id.jristudio.leicaish/.MainActivity
python3 tools/inspect_clip.py rekam-60.mp4 --fps 60
python3 tools/inspect_clip.py pindah-lensa.mp4 --fps 30
```

Tautan unduh GitHub Pages mengarah ke tag `v0.7.0`. Terbitkan APK dengan nama yang sama pada tag tersebut agar tombol unduh aktif.
