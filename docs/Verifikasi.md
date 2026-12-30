# 13 · Hasil verifikasi v0.4.0

**30 Desember 2026.** Build debug dibuat dengan JDK 17, Gradle 8.9 dan SDK Android 35. APK menargetkan API 35 dengan minimum API 30.

| Pemeriksaan | Hasil |
|---|---|
| Build dari keadaan bersih | `:app:clean :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` berhasil. |
| Unit test | 49 lulus. LogicTest 12, RevisionTest 12, StudioTest 11 dan AdaptiveTest 14. Tidak ada yang gagal atau dilewati. |
| Android Lint | Tidak ada temuan. |
| Compose di Robolectric API 34 | Tiga skenario lulus. Potret 393 × 873 dp, lanskap 873 × 393 dp dan identitas aplikasi. Pemeriksaan meliputi pilihan mode, dial, panel cepat, material, FORMAT, rasio, lensa 0,5× dan 2,5× sintetis, ikon adaptif dan layar izin. |
| Shader | Mesa OpenGL ES 3.2 melalui llvmpipe. Semua program berhasil dikompilasi dan ditautkan. Enam puluh empat kasus OES dan JPEG lulus dengan toleransi satu tingkat dari 255. Blur, refraksi, arc, LUT, monokrom dan rotasi encoder juga diperiksa. |
| Penggabungan | Pada empat gambar sintetis ber-noise acak, simpangan baku area diam turun dari 5,467 ke 2,869 tingkat. Area bergerak yang diuji mempertahankan piksel acuan. Pengujian terpisah memeriksa detail lampu dan batas gambar. |
| Waktu video | Clock diuji dengan 60 detik masukan sintetis untuk konversi 30→24, 30→30, 60→24, 60→30 dan 60→60. Duplikasi dan lompatan timestamp ikut diuji. |
| Alat pemeriksa video | MP4 sintetis 60 fps terukur 60,0 fps. Celah 166,7 ms yang sengaja dibuat pada MP4 30 fps terdeteksi di detik 0,8. |
| Paket | `apksigner verify` lulus dengan v2. `zipalign -c -P 16 4` lulus. GLSL di dalam APK sama persis dengan sumber yang diuji. |

### Identitas paket

- Nama launcher **Leica-ish**
- Paket `id.fajri.leicaglass.studio`
- Versi `0.4.0` dengan kode `4`, naik dari `3`
- SHA-256 sertifikat yang sama dengan APK v0.3.0 pembanding `08b2d525c082fc58708a38625d16ada92132fedc1ac4ca871ec00cda76cf45ac`
- SHA-256 APK v0.4.0 `377d692cc0e621f8efe3fa3dff5dea41a5711ac96bc2d1cb8040f7bd82feb177`

### Batas pengujian

Tidak tersedia ponsel fisik melalui ADB. Simulasi Compose menggunakan data kamera contoh dan menonaktifkan renderer kamera serta latar TextureView dalam salinan uji terisolasi. Shader diuji terpisah lewat EGL. Aplikasi di APK tetap menggunakan renderer kamera lengkap. Pemasangan langsung, pergantian sensor saat merekam, kestabilan 30/60 fps, EIS/OIS, audio, hasil malam nyata dan suhu perangkat belum diuji pada perangkat fisik.

Untuk mengulangi simulasi UI, lihat `tools/ui/README.md` dalam ZIP. Pengujian standar dan pemeriksaan shader dijelaskan di bagian build.
