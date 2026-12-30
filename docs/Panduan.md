## 01 · Mulai menggunakan Leica-ish

Versi 0.4.0 dirancang agar pilihan lensa, resolusi dan stabilisasi mengikuti informasi yang diberikan Android. Gunakan perangkat dengan **Android 11 ke atas**, Camera2, OpenGL ES 3.0 dan dukungan tekstur kamera eksternal. Rekaman memerlukan konfigurasi EGL yang bisa dipakai encoder serta encoder AVC yang cocok. Ketersediaan setiap opsi bisa berbeda pada dua kamera di ponsel yang sama.

| Langkah | Hasil yang diharapkan |
|---|---|
| Instal APK debug di atas build v0.3.0 yang sesuai | Ikon lensa bundar dan nama Leica-ish. Pengaturan, profil warna dan LUT lokal tetap terbaca. |
| Izinkan kamera | Pratinjau tampil. Kamera belakang dipilih bila tersedia, lalu kamera depan sebagai cadangan. |
| Buka menu titik → PENGATURAN → Camera Info / Debug | Merek, model, ID perangkat kamera, panjang fokus, orientasi sensor, rentang zoom dan format aktif. |
| Pilih VIDEO dan buka FORMAT | Pilih kombinasi resolusi, laju bingkai, rasio, LUT dan profil datar. Mikrofon harus diaktifkan tersendiri. |
| Pilih MALAM dan tahan ponsel | Ikuti penghitung pengambilan. Setelah ekspor, pemberitahuan menunjukkan berapa gambar yang digabung. |

Aplikasi menyimpan hasil baru di `DCIM/Leica-ish`. Foto lama tetap di lokasi asal. Mengubah nama aplikasi tidak mengubah ID pemasangan Android. Pembaruan di tempat memerlukan paket dan tanda tangan yang cocok.

## 02 · Susunan proyek dan peran tiap komponen

| Komponen | Tanggung jawab |
|---|---|
| `MainActivity.kt` dan `Kit` | Izin kamera dan mikrofon, siklus hidup, orientasi, sensor, pengelolaan suhu, pilihan pengguna dan pemicu rana. |
| `camera/LensCatalog.kt` | Inventaris ID publik, anggota kamera logis, jalur alternatif, perkiraan panjang fokus ekuivalen dan opsi RAW. |
| `camera/Formats.kt` | Irisan ukuran stream, durasi frame minimum, rentang AE dan kemampuan encoder. |
| `camera/CameraEngine.kt` | Satu antrean Camera2 untuk sesi, penggantian lensa, AF/AE, stabilisasi, pengukuran sensor, urutan foto, dan pemulihan dari penolakan. |
| `model/Adaptive.kt` dan `model/Burst.kt` | Kebijakan zoom, waktu presentasi, rencana eksposur dan penyelarasan gambar yang dapat diuji tanpa perangkat. |
| `gpu/PreviewEngine.kt` | Tekstur OES, pemetaan bingkai, tampilan, encoder AVC dan komposisi panel. |
| `gpu/Gl.kt` dan `res/raw` | Program warna, penggabungan temporal, detail, kaca, blur, dan rotasi ekspor. |
| `storage/LibraryWriter.kt` | Ekspor berurutan, watermark, EXIF, JPEG, DNG, Motion dan penyimpanan MediaStore. |
| `ui` | Komposisi pratinjau, panel cepat, dial, format, alat bantu dan diagnostik. |

UI hanya mengirim perubahan lewat antrean kamera. Setiap konfigurasi sesi mendapatkan nomor generasi. Callback yang tertinggal dari sesi lama tidak diperbolehkan mengubah kamera aktif. Pekerjaan ekspor foto berjalan pada antrean terpisah agar pemrosesan bitmap tidak menahan thread kamera.

## 03 · Kontrol dan gestur

- **Fokus**. Ketuk subjek untuk meminta AF dan AE di area yang sesuai dengan crop sensor. Tahan untuk mengunci bila kamera mendukungnya. Seret vertikal untuk kompensasi EV. Kunci mengikuti hasil AF dan AE.
- **Lensa**. Ketuk angka untuk memilih zoom. Tahan dan geser untuk membuka dial busur dengan tanda skala, getaran ringan dan ekuivalen milimeter. Angka abu-abu berada di luar rentang aktif.
- **Menu titik**. Buka panel cepat tiga kolom. Pilihan **Ubah** mengatur urutan kontrol. **GLASS** mengatur material. **ALAT** berisi kurva, zebra, histogram dan bantuan fokus.
- **Kamera depan**. Tombol panah memindahkan kamera di luar perekaman. Dua ID kamera independen membutuhkan pembukaan sesi terpisah.
- **Lanskap**. Bila sistem mengizinkan rotasi otomatis, tombol rana pindah ke sisi kanan. Orientasi keluaran dipertahankan selama klip. Saat rotasi layar dikunci pengguna, aplikasi masih membaca orientasi perangkat untuk metadata.

| Mode | Pemrosesan |
|---|---|
| SINEMATIK | Memprioritaskan 24 fps jika tersedia, menyesuaikan warna. |
| VIDEO | Kamera → shader SDR → permukaan perekam AVC. Suara AAC bersifat opsional. |
| FOTO | JPEG dengan penyesuaian detail dan warna, ditambah penggabungan otomatis pada ISO tinggi bila memungkinkan. |
| POTRET | Zoom dan pengaturan warna kulit. Tidak menghasilkan peta kedalaman. |
| XPAN | Komposisi panorama rasio 65:24 dengan crop tengah. |
| MALAM | Pengambilan bertahap, penyelarasan, penolakan gerakan lokal, pengurangan noise dan perlindungan sorotan. |

## 04 · Material dan daya

**Biasa** menyediakan Solid Matte dan Classic Glass. Solid Matte melewati blur. Classic Glass memburamkan tanpa pembiasan. **Liquid Glass** menambahkan pembiasan di tepi, kilau diagonal, warna tepi, bayangan dalam dan pemisahan warna tipis pada intensitas tinggi. Semua pilihan disimpan dalam preferensi aplikasi.

Pratinjau berwarna masuk ke tekstur perantara. Pass kecil menurunkan resolusi, lalu menerapkan blur horizontal dan vertikal. Lapisan kaca dibatasi pada bentuk kontrol. Dial dan panel memakai sumber yang sama dengan tampilan sehingga latar ikut berubah. Sensor gravitasi atau akselerometer menggerakkan pantulan melalui filter temporal. Kaca, skala, zebra, histogram dan bantuan fokus tidak masuk ke JPEG atau MP4.

Saat merekam tanpa dial atau panel, tekstur blur untuk tombol kecil memakai sepersembilan ukuran linear area sumber. Pada suhu tinggi atau baterai lemah, pengaman mengurangi biaya material. Mode kritis menghentikan perekaman. Jika perangkat mendukung layar 120 Hz, UI dapat mengikuti penyegaran layar. Laju kamera dan encoder mengikuti konfigurasi masing-masing.

## 05 · Lensa, field of view, dan zoom selama merekam

Data utama berasal dari `CameraManager.cameraIdList` dan `CameraCharacteristics`. Untuk kamera logis, katalog juga memeriksa anggota fisik. ID yang sama bisa muncul sebagai kamera publik dan anggota fisik. Jumlah ID tidak selalu sama dengan jumlah lensa yang dapat dibuka aplikasi. Model perangkat hanya dipakai untuk identitas dan diagnostik.

Jika metadata tersedia, perkiraan ekuivalen 35 mm dihitung dari panjang fokus fisik dikalikan 43,27 lalu dibagi diagonal fisik sensor dalam milimeter. Dengan cara ini, kamera makro bersensor kecil tidak otomatis dianggap ultra lebar hanya karena panjang fokus fisiknya pendek. Jika metadata kurang, angka dial menjadi perkiraan. **ID fisik aktif** memberikan bukti perpindahan yang lebih kuat dibanding kecocokan rasio saja.

| Kondisi | Perilaku |
|---|---|
| Rentang rasio kamera utama mencakup nilai di bawah 1× | Aplikasi mengubah `CONTROL_ZOOM_RATIO` pada permintaan berulang di sesi yang sama. Titik terendah dapat berupa 0,5×, 0,6× atau nilai lain. |
| Lensa tele anggota kamera logis | Aplikasi meminta rasio sesuai perkiraan ekuivalen. Firmware memutuskan sensor mana yang dipakai, termasuk kemungkinan crop dalam cahaya rendah. |
| Ultra lebar atau tele merupakan kamera terpisah | Sebelum merekam, aplikasi dapat membuka jalur fisik atau ID publik. Tampilan mempertahankan frame sebelumnya lalu membaur ke gambar baru. |
| Sedang merekam di kamera terpisah | Dial dibatasi pada jangkauan crop kamera tersebut. Perekam tidak dibuka ulang untuk mengganti ID. |
| Permintaan rasio ditolak | Saat merekam, pengontrol memulihkan permintaan terakhir yang diterima. Di luar rekaman, jalur ultra lebar berikutnya bisa diuji. |
| Akses kamera dicabut atau perangkat terputus | Aplikasi mencoba menyelesaikan klip. Bila encoder belum menerima cukup data, file dapat gagal disimpan. |

Tombol crop digital menjalankan interpolasi logaritmik dengan kurva `t²(3−2t)`. Durasi menyesuaikan jarak zoom, sekitar 160–310 ms. Seretan jari membatalkan animasi sebelumnya. Ketukan yang sesuai dengan telefoto terdeteksi dapat langsung meminta rasio tujuan. Waktu yang diperlukan firmware saat membuka sensor lain masih dapat terlihat sebagai jeda singkat pada frame terakhir.

Opsi probe numerik untuk diagnostik dinonaktifkan saat mulai. Probe menggunakan API publik dan menangani ID yang tidak ada atau diblokir. Tidak ada jalur khusus berdasarkan nama merek.

## 06 · Foto dan malam

### Pengukuran dan rencana pengambilan

Pengontrol membaca waktu eksposur dan sensitivitas dari hasil pratinjau terbaru. Pada **FOTO**, apabila ISO mencapai 640, perangkat cukup stabil, dan memori serta kondisi daya memungkinkan, rencana dapat berubah dari satu menjadi tiga gambar. Foto dengan Motion, DNG, flash, HDR pabrikan, mode potret atau JPEG resolusi penuh menggunakan jalur terpisah.

**MALAM** biasanya mengambil empat gambar utama. Saat gerakan tinggi, perangkat dibatasi memori atau sistem sedang menghemat daya, jumlah ini turun menjadi tiga. Kamera tanpa dukungan manual tetap mengambil sejumlah gambar dengan AE otomatis. Penguncian AE dan AWB diminta jika tersedia. Motion dan DNG ditangguhkan di mode malam. Matikan flash untuk mengaktifkan tumpukan.

Bila sensor mengizinkan kontrol manual, `BurstPlan` menghitung sasaran dari waktu eksposur dikalikan ISO. Untuk posisi stabil, sasaran naik sekitar 23 persen dan prioritasnya menurunkan ISO lewat waktu rana yang lebih panjang. Batas waktu sebelum koreksi zoom adalah sekitar 80 ms saat tenang, 33 ms saat bergerak ringan dan 16,7 ms saat bergerak cepat. Di atas 1×, waktu aman dipersingkat lagi. Hasil dijepit ke rentang sensor dan batas durasi frame. Sensor giroskop yang tidak tersedia menggunakan batas menengah.

Jika keadaan memungkinkan, satu gambar tambahan memakai waktu rana sekitar seperempat gambar utama untuk merekam detail lampu terang. Jika permintaan manual pertama ditolak, aplikasi mencoba kembali dengan AE otomatis. Hasil yang sudah tersedia dipertahankan jika salah satu tahap berikutnya gagal.

### Penyelarasan, gerakan dan detail

1. Satu permintaan foto dikirim pada satu waktu. Setiap gambar dipasangkan ke metadata menggunakan timestamp. Aplikasi tidak menyimpan lima bitmap beresolusi penuh sekaligus.
2. Eksportir membentuk peta luminans. Versi yang diperkecil dipakai untuk memperkirakan rasio kecerahan relatif dan perpindahan global. Posisi diperhalus hingga piksel asli. Galat dibatasi agar beberapa lampu terang tidak mendominasi pencarian.
3. Frame dengan pergeseran lebih dari empat persen ukuran bidang atau galat yang melebihi ambang ditolak. Untuk frame yang lolos, `fuse_frag.glsl` mengakumulasi rata-rata berbobot. Piksel yang jauh berbeda atau di luar area tumpang tindih mempertahankan hasil sebelumnya.
4. Gambar pendek yang lolos validasi dipakai hanya pada sorotan yang cukup cocok. Perbedaan intensitas di antara lampu yang semula mengalami kliping dapat muncul lagi. Area tanpa informasi pada seluruh eksposur tetap kehilangan detail.
5. Pass detail meredam variasi kecil di area rata, mempertajam tepi berkontras sedang dan melemahkan penajaman di bayangan serta tepi yang sudah kontras. Kurva luminans mempertahankan hitam dan meringkas sorotan secara bertahap.

Ini adalah fusi gambar yang telah diolah kamera dalam ruang SDR. Penyelarasan mengoreksi translasi global. Putaran besar, paralaks, gerakan kompleks, dan subjek cepat bisa menyebabkan sejumlah frame dilewati. Saat ekspor gabungan gagal, aplikasi mencoba pemrosesan satu frame, lalu penyimpanan dengan crop yang sama atau JPEG asli. Pesan hasil dan tag EXIF `ImageDescription` membantu memeriksa jumlah gambar yang benar-benar dipakai.

## 07 · Warna video dan foto

Pratinjau memakai tekstur kamera eksternal. Ekspor JPEG memakai tekstur 2D dan pass detail tambahan. Kedua jalur menerapkan fungsi warna yang sama dengan setelan yang diambil saat rana ditekan. Pemrosesan gambar oleh firmware pada stream JPEG dan pratinjau bisa berbeda. Efek gabungan beberapa eksposur hanya tersedia setelah pengambilan.

| Pilihan | Pengaruh |
|---|---|
| Leica Authentic | Kontras sedang dan bahu sorotan lembut. Video menggunakan kontras lebih rendah di bayangan, peningkatan saturasi yang terbatas, dan penurunan saturasi mendekati putih. |
| Leica Vivid | Penekanan warna hangat pada nada tengah dengan pembatasan perubahan pada perkiraan warna kulit. |
| Leica B&W HC | Luminans monokrom, kurva kontras tinggi dan grain yang bisa diatur. |
| LUT | Preset, atau impor file `.cube` RGB 3D ukuran 2–65 dengan batas 16 MiB. Data diproses lokal. |
| FAKE LOG | Kurva datar SDR 8-bit sebelum LUT. True LOG dinonaktifkan karena jalur ini menghasilkan AVC SDR. |

Di Android 14 ke atas, katalog membaca warna yang diumumkan untuk stream PRIVATE dengan rentang dinamis standar. Aplikasi meminta sRGB untuk sesi video jika didukung. Jika konfigurasi opsional tidak diterima, aplikasi mencoba pengaturan standar kamera. Kemampuan 10-bit yang dilaporkan kamera hanya menjadi informasi diagnostik. File keluaran tetap SDR.

Di video, permintaan kamera memakai template rekam, fokus berkelanjutan jika tersedia, metering AE, AWB otomatis serta deteksi kedipan lampu otomatis bila didukung. Pengurangan noise dan edge mode memakai pilihan cepat yang diumumkan perangkat. Jika warna berubah ketika berpindah lensa, cek apakah ID sensor juga berubah. Perbedaan optik, karakter sensor, dan keputusan firmware bisa tetap terlihat.

## 08 · Orientasi, watermark dan penyimpanan

Matriks sensor memakai `SENSOR_ORIENTATION`, arah kamera dan rotasi layar. Untuk kamera belakang sudut relatif ialah orientasi sensor dikurangi rotasi layar, lalu dinormalisasi modulo 360°. Untuk kamera depan aplikasi menjumlahkan keduanya dan mencerminkan sumbu horizontal tepat satu kali pada ruang tampilan.

1. `SurfaceTexture.getTransformMatrix` memberi transformasi buffer dari produsen. `QueueAxes` memisahkan rotasi dan pembalikan sumbu tanpa membuang inset atau crop yang diterapkan produsen.
2. `Geometry.frame` menukar dimensi pada putaran 90° dan 270°. Ia menghitung irisan bidang sensor yang dipakai pratinjau dan JPEG, lalu melakukan center crop sesuai rasio yang dipilih.
3. Vertex shader menghitung koordinat sampel kamera pada tiga titik segitiga. Interpolator GPU meneruskan koordinat ke fragment shader. Pemetaan yang sama dipakai terbalik untuk daerah fokus.
4. Eksportir JPEG menerapkan crop dan koreksi sensor sebelum menulis orientasi yang masih tersisa ke EXIF. Video potret disimpan pada ukuran encoder lanskap dengan putaran seperempat dan kompensasi pada metadata MP4. Video lanskap langsung memakai orientasi tekstur lanskap.

Aktifkan **WATERMARK** atau **PENGATURAN → Watermark model perangkat**. Label memadukan `Build.BRAND` dan `Build.MODEL` dengan profil warna. Spasi dan pengulangan merek dibersihkan. Nama yang panjang otomatis diperkecil. Jika ROM mengembalikan nomor model, nomor tersebut yang tampil. Aplikasi tidak mengganti nomor dengan nama dagang dari tabel perangkat.

MediaStore menerima file dengan status tertunda dan memublikasikannya setelah penulisan selesai. Apabila publikasi gagal, entri yang belum selesai dibersihkan. JPEG standar mendapat watermark bila dipilih. **FULL RES** menyimpan JPEG asli tanpa pemrosesan aplikasi, termasuk tanpa watermark dan LUT. DNG memuat data sensor dari kamera yang mendukung RAW. Motion menyisipkan klip singkat tanpa suara pada JPEG. Dukungan pemutaran Motion bergantung pada galeri.

## 09 · Video, stabilisasi dan waktu antarframe

### Format

`CameraFormats` memeriksa ukuran keluaran SurfaceTexture, durasi frame minimum dan rentang FPS AE pada kamera. Ia mencocokkannya dengan kemampuan encoder AVC perangkat keras yang mendukung input permukaan, ukuran, fps dan bitrate. Pilihan **720p**, **HD** (1080), **2K** (1440) dan **4K** (2160) mengikuti tinggi stream lanskap. Rasio **4:3 FULL** memerlukan stream dengan bidang pandang dan ukuran yang memadai. Pilihan 60 fps memerlukan informasi durasi frame yang mendukung. Kemampuan 8K di panel adalah laporan kamera saja.

Bila kombinasi yang dipilih tidak valid pada lensa baru, aplikasi mencari format yang kompatibel. Perangkat dapat menolak sesi saat pembukaan meski metadata mengizinkannya. Rekaman yang gagal dibuat perlu dimulai ulang setelah pemilihan format cadangan. Untuk pemeriksaan awal, gunakan HD 30 fps bila tersedia.

### Stabilisasi

| Kondisi awal | Permintaan otomatis |
|---|---|
| 720 atau 1080 hingga 30 fps | Prioritaskan EIS dan gunakan preview stabilization jika tersedia. |
| Di atas 1080 atau 30 fps | Prioritaskan OIS bila tersedia. Jika tidak ada OIS, coba EIS. |
| Hanya satu jenis stabilisasi | Gunakan jenis yang didukung. |
| Tidak ada dukungan | OFF. Tidak dilakukan stabilisasi buatan yang menambah crop. |

Saat meminta EIS, aplikasi menyerahkan pengendalian optik kepada firmware. Saat memilih OIS sendiri, aplikasi mematikan permintaan EIS. Pengontrol memeriksa metadata hasil setelah kamera berjalan. Jika kamera terus mengembalikan OFF selama sekitar satu detik dan ada pilihan kedua, pengontrol mencoba pilihan itu sekali. Ketuk ikon stabilisasi untuk memilih secara manual. Bandingkan **Permintaan** dan **hasil** di Camera Info. Apabila metadata tidak dilaporkan, aktivitas stabilisasi tidak dapat dipastikan.

### Jalur frame

- Kamera menghasilkan satu stream ke tekstur OES. Notifikasi yang menumpuk digabung agar GL memproses frame terbaru.
- Shader warna berjalan satu kali. Hasilnya diteruskan ke encoder sebelum komposisi kaca, dial dan teks. Histogram dengan pembacaan piksel dimatikan selama rekaman.
- `FrameClock` memetakan timestamp kamera ke jam monotonic dan interval sasaran. Timestamp duplikat dilewati. Selang yang hilang tetap tercatat agar klip tidak dipercepat secara artifisial.
- Jika beban tinggi, hanya pembaruan jendela bidik yang dapat dibatasi ke 30 fps. Target encoder tetap sesuai FORMAT.
- **Camera Info / Debug** menunjukkan jumlah frame yang diajukan, perkiraan interval kosong sebelum encoder, dan riwayat ID fisik klip terakhir jika firmware menyediakannya. Angka ini perlu dibandingkan dengan timestamp MP4 karena encoder dan penyimpanan masih bisa memengaruhi hasil.

## 10 · Build, instalasi dan debugging

Gunakan Android Studio, JDK 17, SDK 35, Build Tools 35.0.0, Gradle Wrapper 8.9, Android Gradle Plugin 8.7.3 dan Kotlin 2.0.21. Buka direktori `Leica-ish` dari ZIP. Proyek tidak memerlukan NDK. Gradle mengunduh dependensi saat build pertama bila belum tersimpan lokal.

```sh
./gradlew :app:clean :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb devices -l
adb install -r Leica-ish-v0.4.0-debug.apk
adb shell am start -n id.fajri.leicaglass.studio/id.fajri.leicaglass.MainActivity
adb logcat -s GlassCamera GlassGL GlassExport
```

Build lokal menghasilkan `app/build/outputs/apk/debug/app-debug.apk`. Gunakan `gradlew.bat` pada Windows. Sertifikat debug lokal biasanya berbeda dari sertifikat APK yang diterbitkan bersama panduan ini. Jika Anda memiliki keystore debug yang sesuai, atur `LEICA_ISH_DEBUG_STORE` ke path absolut sebelum build. Jangan memasukkan kunci privat ke repositori atau ZIP.

Untuk menguji sesi tanpa kabel, buka panel pengaturan dan gunakan **Salin laporan**. Sertakan mode, resolusi, fps, apakah audio aktif, serta urutan zoom yang dipilih. Periksa isi laporan sebelum membagikannya karena terdapat model perangkat dan informasi kamera.

### Memeriksa hasil MP4

Salin klip dari ponsel ke komputer. Pasang Python 3 dan FFmpeg yang menyediakan `ffprobe`. Gunakan nilai fps yang dipilih saat merekam.

```sh
python3 tools/inspect_clip.py contoh.mp4 --fps 30
python3 tools/check_gles.py
```

Alat pertama menghitung fps dari durasi antar-timestamp, median, persentil ke-95, interval terpanjang, urutan waktu dan lokasi jeda yang melampaui 1,5 kali periode target. Contohnya 30 fps berarti interval ideal sekitar 33,33 ms. Jeda di atas 50 ms ditandai. Alat kedua menggunakan Mesa EGL dan GLES pada Linux untuk menguji shader langsung pada data terkendali.

## 11 · Protokol uji perangkat

| Skenario | Cara mengecek |
|---|---|
| Pembaruan | Bandingkan paket dan sertifikat APK. Pasang di atas v0.3.0. Periksa nama, ikon, material, LUT dan thumbnail lama. |
| Orientasi | Foto pola kotak dengan kamera belakang dan depan pada masing-masing arah. Bandingkan lingkaran, garis tepi, huruf dan posisi watermark pada JPEG. Ulangi untuk 3:4, 9:16, persegi dan Full. |
| Pergantian lensa | Di tempat terang, rekam 20 detik dari posisi yang sama. Ketuk ultra lebar, 1×, tele yang tersedia, lalu 1×. Pastikan ada satu file. Periksa sudut pandang dan riwayat ID fisik. |
| Pembatasan ROM | Saat kamera memerlukan ID terpisah, cek batas dial selama merekam. Pastikan tidak ada perpindahan sesi saat mengetuk nilai yang di luar jangkauan. |
| Kelancaran | Uji HD 30, HD 60 dan 4K yang ditawarkan. Rekam gerakan menyamping. Bandingkan langkah waktu di MP4 dengan laporan sebelum encoder. Periksa sinkronisasi audio. |
| Stabilisasi | Ulangi lintasan pendek dengan OFF, EIS dan OIS bila ada. Perhatikan getaran dan perubahan bidang pandang. Periksa metadata yang dikembalikan. |
| Malam | Foto teks kecil di dekat lampu dengan flash mati. Bandingkan hasil FOTO dan MALAM dari titik yang sama. Ulangi dengan tangan bergerak di depan kamera. Periksa tag jumlah frame dan detail sorotan. |
| Daya dan gangguan | Uji mode hemat daya, penolakan mikrofon, perpindahan aplikasi dan rotasi saat tidak merekam. Amati apakah kamera dapat dibuka kembali. |

Kecepatan buka lensa fisik, ketersediaan telefoto pada cahaya rendah, stabilisasi dan fps berkelanjutan ditentukan bersama oleh firmware, perangkat keras, suhu dan aplikasi. Catat hasil secara terpisah untuk setiap lensa dan kombinasi format.

## 12 · Referensi teknis Android

- [CameraCharacteristics](https://developer.android.com/reference/android/hardware/camera2/CameraCharacteristics) untuk kemampuan lensa, sensor, range zoom dan stabilisasi.
- [CaptureRequest](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest) dan [CaptureResult](https://developer.android.com/reference/android/hardware/camera2/CaptureResult) untuk membedakan permintaan dari metadata hasil.
- [Kamera logis dan fisik](https://developer.android.com/media/camera/camera2/multi-camera) untuk hubungan antarsensor.
- [SurfaceTexture](https://developer.android.com/reference/android/graphics/SurfaceTexture) untuk transformasi dan timestamp.
- [MediaRecorder](https://developer.android.com/reference/android/media/MediaRecorder) untuk perekaman ke MP4 dan orientasi, serta [MediaStore](https://developer.android.com/reference/android/provider/MediaStore) untuk penyimpanan.
- [Ikon adaptif](https://developer.android.com/develop/ui/views/launch/icon_design_adaptive) untuk lapisan ikon dan mask launcher.
