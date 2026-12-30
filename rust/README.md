# ishplanes

`StillData.read` memanggil `NativePlanes.tryCopy` untuk plane langsung YUV_420_888. JNI di `bridge.c` mengambil alamat buffer beserta posisi dan panjang. Rust memvalidasi stride, offset dan ukuran dengan aritmetika yang memeriksa overflow. Y disalin per baris untuk stride piksel 1. V dan U ditulis berselang-seling ke tujuan NV21 yang sama. Pointer hanya dipakai selama panggilan JNI. Jalur Kotlin menangani buffer nonlangsung atau perangkat yang gagal memuat pustaka.

Jalur JPEG langsung dari sensor serta shader warna dan fusi foto di GPU tidak memakai konversi ini. Manfaat waktu eksekusi bergantung pada format keluaran kamera dan perangkat.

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
