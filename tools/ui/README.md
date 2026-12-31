# Pengujian antarmuka terisolasi

`LayoutTest.kt` adalah sumber pengujian tambahan di luar 80 unit test utama. Jalankan dalam **salinan proyek terpisah** agar simulasi tidak mengubah APK kamera Anda.

1. Di salinan itu, salin `tools/ui/LayoutTest.kt` ke `app/src/test/java/id/jristudio/leicaish/`.
2. Untuk simulasi saja, komentari pemanggilan `gpu.start()` di `MainActivity.kt`. Ganti pemanggilan `LiveGlass(…)` di `ui/Panels.kt` dan `ui/Controls.kt` dengan `Spacer(Modifier.matchParentSize())`. Robolectric memakai data lensa buatan dan tidak terhubung ke permukaan kamera.
3. Tambahkan blok berikut pada akhir `app/build.gradle.kts` di salinan uji.

```kotlin
android.testOptions.unitTests.isIncludeAndroidResources = true
dependencies {
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
tasks.withType<Test>().configureEach {
    maxHeapSize = "1700m"
}
```

4. Jalankan `./gradlew :app:testDebugUnitTest --tests '*LayoutTest*'` dan lihat PNG hasil di direktori kerja modul `app`. Robolectric memerlukan artefak SDK 34. Saat pertama kali dijalankan, siapkan koneksi untuk dependensi tersebut.

Kembalilah ke proyek asli untuk membangun APK. Gunakan `python3 tools/check_gles.py` untuk validasi pixel shader terpisah.

## Hasil simulasi v0.8.0

Pratinjau kamera dan kaca dinamis sengaja diisolasi di Robolectric. Latar hitam pada simulasi menunjukkan area yang memakai kamera atau GPU pada ponsel. Gambar contoh watermark dibuat langsung oleh renderer aplikasi.

[Pengaturan](../../docs/ui/Umum.png) · [Rekam Video](../../docs/ui/Video.png) · [Gaya](../../docs/ui/Gaya.png) · [Live Photo](../../docs/ui/Live.png) · [Liquid Glass](../../docs/ui/LiquidGlass.png) · [Template](../../docs/ui/Foto.png) · [Watermark](../../docs/ui/Watermark.png)
