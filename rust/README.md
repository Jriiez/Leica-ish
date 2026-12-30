# ishplanes

`StillData.read` memanggil `NativePlanes.tryCopy` untuk plane langsung YUV_420_888. JNI di `bridge.c` mengambil alamat buffer beserta posisi dan panjang. Rust memvalidasi stride, offset dan ukuran dengan aritmetika yang memeriksa overflow. Y disalin per baris untuk stride piksel 1. V dan U ditulis berselang-seling ke tujuan NV21 yang sama. Pointer hanya dipakai selama panggilan JNI. Jalur Kotlin menangani buffer nonlangsung atau perangkat yang gagal memuat pustaka.

Jalur JPEG langsung dari sensor serta shader warna dan fusi foto di GPU tidak memakai konversi ini. Manfaat waktu eksekusi bergantung pada format keluaran kamera dan perangkat.

## Pemrosesan warna Vulkan

`bridge.c` menghubungkan `id.jristudio.leicaish.gpu.NativeVk` dengan Rust. Modul `src/vulkan.rs` menyertakan SPIR-V selaras empat byte dan mengubah parameter warna menjadi push constants. `renderer.c` mengelola device, render pass, pipeline grafis, descriptor, dua gambar RGBA8 dan tiga slot perintah. Setiap slot memakai fence dan semaphore. Satu pasangan gambar dipakai kembali dengan sinkronisasi dua arah.

Pada Android, dua `AHardwareBuffer` berbagi memori dengan EGLImage dan Vulkan. Fence Android diekspor atau diimpor lewat `SYNC_FD`. GLES mengubah tekstur OES dan matriks orientasi menjadi masukan, lalu menyajikan hasil render Vulkan ke layar dan encoder. Lapisan kaca memakai kompositor yang sama. Impor yang gagal mengembalikan pemrosesan warna ke GLES. Jangan menyamakan keberhasilan simulasi dengan ketersediaan interop pada semua driver Android.

## Build ulang

Paket ini memakai Rust 1.86.0 dan NDK r27d di Linux. Tidak ada dependensi Cargo eksternal. Skrip memakai Cargo untuk arsip statis dan Clang NDK untuk menghubungkan shim JNI sebagai pustaka Android. `cargo-ndk` tidak diperlukan.

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
export ANDROID_NDK_HOME=/lokasi/android-ndk-r27d
cargo test --offline --manifest-path rust/Cargo.toml
bash rust/build-android.sh
./gradlew :app:assembleDebug
```

Jalankan dari akar proyek. Biner dibuat ulang di `app/src/main/jniLibs/<abi>/libishplanes.so`, dengan alignment LOAD 16 KiB. Untuk mengganti host, atur `NDK_HOST` sesuai folder `toolchains/llvm/prebuilt` milik NDK. Pengujian fungsi pack menyertakan padding, offset, stride piksel bervariasi, ukuran tidak valid dan overflow.

Skrip build memakai Python 3 di `shaders/compile.py` untuk menghasilkan shader fragmen dari `app/src/main/res/raw/grade_frag.glsl` dan menjalankan `glslc` dari NDK. Bangun ulang semua ABI setelah mengubah fungsi warna bersama, parameter atau antarmuka JNI.

## Pengujian tanpa kamera

Jalankan `bash tools/check_vulkan.sh` dari akar proyek di Linux x86_64 dengan `ANDROID_NDK_HOME`, Cargo, kompiler C, libvulkan.so.1 dan implementasi Vulkan 1.3 aktif. Uji memakai jalur Vulkan yang sama dengan masukan dan keluaran buffer host. Uji ini tidak menjalankan EGL native fence Android. Untuk jalur GLES, jalankan `python3 tools/check_gles.py` dengan Mesa EGL dan GLES.
