## 01 · Mulai menggunakan Leica-ish

Versi 0.8.0 dirancang agar pilihan lensa, resolusi dan stabilisasi mengikuti informasi yang diberikan Android. Gunakan perangkat dengan **Android 11 ke atas**, Camera2, OpenGL ES 3.0 dan dukungan tekstur kamera eksternal. Rekaman memerlukan konfigurasi EGL yang bisa dipakai encoder serta encoder AVC atau HEVC yang cocok. Ketersediaan setiap opsi bisa berbeda pada dua kamera di ponsel yang sama.

| Langkah | Hasil yang diharapkan |
|---|---|
| Pasang satu APK versi 0.8.0 | Pembaruan dari v0.7.0 dapat mempertahankan data bila ID dan sertifikat sama. Versi sebelum v0.7.0 memakai ID berbeda. |
| Izinkan kamera | Camera2 mencari kamera logis dan fisik. Probe tambahan hanya berjalan bila tidak ada jalur standar ultra-wide. |
| Buka menu titik → SETELAN → Camera Info / Debug | Merek, model, ID perangkat kamera, panjang fokus, orientasi sensor, rentang zoom dan format aktif. |
| Pilih VIDEO dan buka FORMAT | Pilih kombinasi resolusi, laju bingkai, rasio, LUT dan profil datar. Mikrofon harus diaktifkan tersendiri. |
| Pilih MALAM dan tahan ponsel | Ikuti penghitung pengambilan. Setelah ekspor, pemberitahuan menunjukkan berapa gambar yang digabung. |

Aplikasi menyimpan hasil baru di `DCIM/Leica-ish`. Foto lama tetap di lokasi asal. Simpan salinan LUT yang diimpor ke aplikasi lama sebelum mencopotnya. Pembaruan berikutnya memerlukan paket dan tanda tangan yang cocok.

## 02 · Susunan proyek dan peran tiap komponen

| Komponen | Tanggung jawab |
|---|---|
| `MainActivity.kt` dan `Kit` | Izin kamera dan mikrofon, siklus hidup, orientasi, sensor, pengelolaan suhu, pilihan pengguna dan pemicu rana. |
| `camera/LensCatalog.kt` | Inventaris ID publik, anggota kamera logis, jalur alternatif, perkiraan panjang fokus ekuivalen dan opsi RAW. |
| `camera/Formats.kt` | Irisan ukuran stream, durasi frame minimum, rentang AE dan kemampuan encoder. |
| `model/StreamPolicy.kt` | Pemilihan jalur 60 fps, validasi laju sensor, batas pergantian lensa, pemulihan format dan masa berlaku cache. |
| `camera/CameraEngine.kt` | Satu antrean Camera2 untuk sesi, penggantian lensa, AF/AE, stabilisasi, pengukuran sensor, urutan foto, dan pemulihan dari penolakan. |
| `model/Adaptive.kt` dan `model/Burst.kt` | Kebijakan zoom, waktu presentasi, rencana eksposur dan penyelarasan gambar yang dapat diuji tanpa perangkat. |
| `gpu/PreviewEngine.kt` | Tekstur OES, pemetaan bingkai, tampilan, encoder AVC atau HEVC dan komposisi panel. |
| `gpu/VulkanGrade.kt`, `rust/src/vulkan.rs` dan `rust/renderer.c` | Interop EGL dengan Vulkan 1.3, pemuatan SPIR-V, parameter warna, antrean GPU dan fence. |
| `gpu/Gl.kt` dan `res/raw` | Program warna, penggabungan temporal, detail, kaca, blur, dan rotasi ekspor. |
| `storage/LibraryWriter.kt` | Ekspor berurutan, watermark, EXIF, JPEG, HEIF, DNG, Motion dan penyimpanan MediaStore. |
| `ui` | Komposisi pratinjau, panel cepat, dial, format, alat bantu dan diagnostik. |

UI hanya mengirim perubahan lewat antrean kamera. Setiap konfigurasi sesi mendapatkan nomor generasi. Callback yang tertinggal dari sesi lama tidak diperbolehkan mengubah kamera aktif. Pekerjaan ekspor foto berjalan pada antrean terpisah agar pemrosesan bitmap tidak menahan thread kamera.

## 03 · Kontrol dan gestur

- **Fokus**. Ketuk subjek untuk meminta AF dan AE di area yang sesuai dengan crop sensor. Tahan untuk mengunci bila kamera mendukungnya. Seret vertikal untuk kompensasi EV. Kunci mengikuti hasil AF dan AE.
- **Warna cepat**. Ketuk lencana di atas untuk mengganti LEICA AUTH, LEICA VIBR dan STYLE ORIG. FILTER memberi akses ke hitam putih kontras tinggi. Original melewati kurva profil. Tona, kehangatan dan LUT tetap dapat mengubah hasil.
- **Lensa**. Ketuk angka atau cubit pratinjau dengan dua jari. Tahan dan seret deret zoom untuk membuka dial dengan skala ekuivalen milimeter. Angka abu-abu berada di luar rentang aktif.
- **Menu titik**. Buka panel cepat tiga kolom. Pilih **Lainnya → Ubah** untuk mengatur urutan kontrol tambahan. **GLASS** mengatur material. **ALAT** berisi kurva, zebra, histogram dan bantuan fokus.
- **Kamera depan**. Tombol panah memindahkan kamera di luar perekaman. Dua ID kamera independen membutuhkan pembukaan sesi terpisah.
- **Lanskap**. Bila sistem mengizinkan rotasi otomatis, tombol rana pindah ke sisi kanan. Orientasi keluaran dipertahankan selama klip. Saat rotasi layar dikunci pengguna, aplikasi masih membaca orientasi perangkat untuk metadata.

| Mode | Pemrosesan |
|---|---|
| SLO-MO | Mode untuk format 60 fps. Gandakan waktu presentasi agar diputar pada 30 fps dengan kecepatan separuh, tanpa mikrofon. |
| SINEMATIK | Memprioritaskan 24 fps jika tersedia, menyesuaikan warna. |
| VIDEO | Kamera → shader SDR → permukaan perekam H.264 atau HEVC. HDR10+ memakai jalur kamera langsung. Suara AAC bersifat opsional. |
| FOTO | JPEG atau HEIF dengan penyesuaian detail dan warna, ditambah penggabungan otomatis pada ISO tinggi bila memungkinkan. |
| POTRET | Zoom dan pengaturan warna kulit. Tidak menghasilkan peta kedalaman. |
| XPAN | Komposisi panorama rasio 65:24 dengan crop tengah. |
| MALAM | Pengambilan bertahap, penyelarasan, penolakan gerakan lokal, pengurangan noise dan perlindungan sorotan. |

### Panel dan gestur baru

- Geser bar mode hingga pilihan yang diinginkan berada di tengah. Lepaskan untuk berpindah mode. Thumbnail dan tombol ganti kamera kembali saat kapsul mengecil. Galeri sistem menangani ACTION_VIEW untuk URI MediaStore hasil terakhir, termasuk HEIF dan MP4. Jika belum ada hasil, tombol belum aktif.
- **Foto** menampilkan kilat, Live dan kartu gaya. Pilih ikon kartu, geser di pratinjau, lalu ketuk atau seret skala **TONA** dan **KEHANGATAN**. Ketuk dua kali skala untuk kembali ke nol. Ikon penggeser membuka intensitas, kontras, vignette, grain dan tint. X kembali ke kamera dengan nilai saat ini.
- **Video** menampilkan kilat dan lencana resolusi. Ketuk lencana atau buka menu titik → **FORMAT**. Pilih resolusi dan laju bingkai, lalu buka **Lanjutan** untuk rasio, LUT dan LOG. Tombol **AKSI** menggilir pilihan stabilisasi yang dilaporkan perangkat.
- **Pengaturan** dapat dibuka dari menu titik lewat SETELAN di Foto atau roda gigi di Video. Sentuh, tahan atau seret sakelar. Buka Rekam Video untuk memilih ukuran dan fps, Format untuk mengatur JPEG/HEIF dan H.264/HEVC, atau Pertahankan Pengaturan untuk membuka mode terakhir.
- Di **Komposisi**, pilih grid, waterpas, tanda tengah serta cermin kamera depan. Di **Rekam Video**, aktifkan Perekaman AOD untuk meredupkan layar setelah tiga menit. Ketuk layar untuk menyalakannya lagi.
- Lokasi mati pada pemasangan baru. Saat diaktifkan, aplikasi meminta izin dan menerima posisi selama kamera aktif. Hanya posisi terbaru yang masih valid dipakai pada foto dan video. Matikan jika tidak ingin membagikan koordinat di metadata.

## 04 · Material dan daya

Buka **Pengaturan → Liquid Glass**. Ketuk VIDEO, FOTO atau PRO pada ilustrasi untuk melihat bentuk kapsul. Atur **Jernih → Berwarna**, gaya Liquid Glass, Buram atau Mati, serta Camera UI iOS 26 atau iOS 27. Pada Liquid Glass, sesuaikan blur, refraksi dan kilau tepi. UV mengacu pada area kamera di layar. Shader membalik Y satu kali dan meredam area di luar kamera agar baris piksel tepi tidak memanjang.

GPU mengecilkan latar, lalu menyaringnya dengan Gaussian terpisah 13 tap horizontal dan vertikal. Pada tingkat blur yang tinggi, Liquid Glass mengulangnya dengan radius lebih kecil. Jarak dari tepi dan arah normal menentukan seberapa jauh cahaya dibelokkan. Latar yang terang menerima lapisan lebih gelap agar teks terbaca. Kaca, dial, zebra dan indikator fokus hanya muncul di layar. Latar panel memakai satu pembalikan koordinat vertikal dan pembatasan ke piksel tepi pratinjau. Panel bawah tidak lagi memantulkan gambar terbalik.

Kapsul mode menampilkan pantulan langsung bila daya dan beban grafis memungkinkan. Saat merekam, pada 60 fps atau resolusi 4K, kapsul memakai lapisan ringan. Pengaman dapat mereduksi efek saat panas atau baterai rendah. Perangkat yang mencapai suhu kritis akan menghentikan rekaman.

## 05 · Lensa, field of view, dan zoom selama merekam

Data utama berasal dari `CameraManager.cameraIdList` dan `CameraCharacteristics`. Untuk kamera logis, katalog juga memeriksa anggota fisik. ID yang sama bisa muncul sebagai kamera publik dan anggota fisik. Jumlah ID tidak selalu sama dengan jumlah lensa yang dapat dibuka aplikasi. Model perangkat hanya dipakai untuk identitas dan diagnostik.

Bila pergantian ID gagal saat merekam, aplikasi mencoba membuka kembali kamera asal satu kali. Jika kedua kamera tidak merespons, aplikasi mencoba menyelesaikan klip.

Jika metadata tersedia, perkiraan ekuivalen 35 mm dihitung dari panjang fokus fisik dikalikan 43,27 lalu dibagi diagonal fisik sensor dalam milimeter. Dengan cara ini, kamera makro bersensor kecil tidak otomatis dianggap ultra lebar hanya karena panjang fokus fisiknya pendek. Jika metadata kurang, angka dial menjadi perkiraan. **ID fisik aktif** memberikan bukti perpindahan yang lebih kuat dibanding kecocokan rasio saja.

| Kondisi | Perilaku |
|---|---|
| Rentang rasio kamera utama mencakup nilai di bawah 1× | Aplikasi mengubah `CONTROL_ZOOM_RATIO` pada permintaan berulang di sesi yang sama. Titik terendah dapat berupa 0,5×, 0,6× atau nilai lain. |
| Lensa tele anggota kamera logis | Aplikasi meminta rasio sesuai perkiraan ekuivalen. Firmware memutuskan sensor mana yang dipakai, termasuk kemungkinan crop dalam cahaya rendah. |
| Ultra lebar atau tele merupakan kamera terpisah | Sebelum merekam, aplikasi dapat membuka jalur fisik atau ID publik. Tampilan mempertahankan frame sebelumnya lalu membaur ke gambar baru. |
| Sedang merekam di kamera terpisah | Untuk **1080p 30 fps, 16:9, SDR**, aplikasi mempertahankan encoder, audio jika aktif dan satu MP4. Aplikasi memakai ulang permukaan dan perangkat kamera bila memungkinkan. Sumber 720p 30 bisa diperbesar dengan pemberitahuan. Telefoto terpisah, SLO-MO dan HDR10+ tidak memakai jalur ini. |
| Permintaan rasio ditolak | Saat merekam, pengontrol memulihkan permintaan terakhir yang diterima. Di luar rekaman, jalur ultra lebar berikutnya bisa diuji. |
| Akses kamera dicabut atau perangkat terputus | Aplikasi mencoba menyelesaikan klip. Bila encoder belum menerima cukup data, file dapat gagal disimpan. |

Preset memakai interpolasi logaritmik selama **250–350 ms**. `Choreographer` menjadwalkan pembaruan mengikuti layar. `ZoomMailbox` hanya menyimpan target cubitan atau dial terakhir. `ZoomCadence` mempertahankan sisa waktu antarframe agar layar 90 Hz dapat menjadwalkan 60 pengiriman per detik. Setelah jeda panjang, pengendali membuang kesempatan kirim yang terlewat dan selalu mengirim rasio akhir.

Klik ringan pada dial dan cubitan, serta klik tanda utama pada preset, memerlukan dukungan `PRIMITIVE_LOW_TICK` dan `PRIMITIVE_TICK` serta haptik sistem aktif. Pemeriksaan dilakukan dengan `areAllPrimitivesSupported` pada API 31 ke atas. Jika syarat tidak terpenuhi, zoom tidak mengaktifkan motor. Interval minimum 36 ms untuk tanda utama dan 58 ms untuk klik ringan.

Sesudah izin kamera diberikan, aplikasi mengutamakan `CONTROL_ZOOM_RATIO_RANGE`, anggota fisik kamera logis dan ID publik. Hanya bila jalur standar ultra-wide belum ditemukan, aplikasi dapat memeriksa kandidat **2, 3, 4, 21** melalui Camera2. Hasil tambahan yang berhasil disimpan di `SharedPreferences` selama tujuh hari. Hasil kosong diperiksa kembali setelah satu jam. Perubahan firmware atau daftar ID membatalkan cache. **Pindai ulang** memaksa pemeriksaan baru. Sistem bisa menolak akses walau kamera bawaan dapat memakai lensa tersebut.

Untuk ultra-wide, aplikasi memilih pratinjau hingga 3,2 MP dan memprioritaskan detail gambar ketika rasio yang paling cocok hanya tersedia pada ukuran kecil. Foto normal memakai JPEG hingga 13,2 MP atau YUV hingga 8,5 MP jika tersedia. Kontrol `NOISE_REDUCTION_MODE_HIGH_QUALITY` dan `EDGE_MODE_HIGH_QUALITY` diminta pada jalur foto yang mendukungnya. Filter bilinear pada shader meredam bintik warna di bidang rata sambil menjaga garis tepi.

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

### Jalur warna grafis

Setelah pratinjau aktif, lihat **Camera Info / Debug → Backend**. Aplikasi memeriksa `FEATURE_VULKAN_HARDWARE_VERSION` minimal 1.3, versi driver, impor buffer dan pertukaran fence. Saat tersedia, GLES menerima tekstur eksternal kamera dan menyiapkan orientasi ke `AHardwareBuffer`. Vulkan menjalankan pipeline grafis SPIR-V untuk warna pratinjau dan video SDR. EGL menerima hasil dari buffer kedua untuk pratinjau, transisi dan encoder. Jika pembukaan atau render Vulkan gagal, pengolah mencoba frame tersebut melalui OpenGL ES.

Kartu gaya, LUT 3D impor dan ekspor foto menggunakan OpenGL ES. Shader Vulkan menggunakan fungsi warna yang dihasilkan dari sumber GLSL bersama. HDR10+ memakai output langsung kamera. Hemat daya dan kestabilan antarperangkat perlu diukur terpisah.

Pratinjau memakai tekstur kamera eksternal. Ekspor JPEG dan HEIF memakai tekstur 2D dan pass detail tambahan. Kedua jalur menerapkan fungsi warna yang sama dengan setelan yang diambil saat rana ditekan. Pemrosesan gambar oleh firmware pada stream JPEG dan pratinjau bisa berbeda. Efek gabungan beberapa eksposur hanya tersedia setelah pengambilan.

| Pilihan | Pengaruh |
|---|---|
| Leica Authentic | Kurva S dengan bayangan pekat, kompensasi nada tengah, bahu sorotan lembut, dan pemisahan merah, kuning dan hijau. Video menggunakan kontras lebih rendah di bayangan, peningkatan saturasi yang terbatas, dan penurunan saturasi mendekati putih. |
| Leica Vibrant | Sorotan terkompresi, nada tengah lebih terang dan saturasi bertambah selektif dengan pembatasan perubahan pada perkiraan warna kulit. |
| Leica B&W High Contrast | Luminans monokrom dengan bobot R/G/B 30/62/8, mikro-kontras dari empat tetangga, kurva lebih curam dan grain yang bisa diatur. |
| LUT | Preset, atau impor file `.cube` RGB 3D ukuran 2–65 dengan batas 16 MiB. Data diproses lokal. |
| FAKE LOG | Kurva datar SDR 8-bit sebelum LUT. True LOG dinonaktifkan karena profil SDR ini tidak memuat LOG asli. |

Di Android 14 ke atas, katalog membaca warna yang diumumkan untuk stream PRIVATE dengan rentang dinamis standar. Aplikasi meminta sRGB untuk sesi video jika didukung. Jika konfigurasi opsional tidak diterima, aplikasi mencoba pengaturan standar kamera. Pada Android 13 ke atas, sakelar HDR10+ memerlukan profil HEVC 10-bit HDR10+ dari perekam serta dukungan Camera2 untuk merekam HDR10+ bersama pratinjau SDR pada kamera belakang. Jalur ini mengirim keluaran sensor langsung ke encoder dan melewati gaya SDR. Jika ponsel menolak sesi tersebut, aplikasi memberi peringatan. Matikan HDR10+ untuk kembali merekam dalam SDR.

Intensitas 0% menghilangkan karakter profil beserta vignette dan grain. TONA dan KEHANGATAN tetap dapat digunakan secara terpisah. Intensitas 100% memakai profil penuh. FAKE LOG mengganti kurva profil dan diterapkan sebelum LUT. Vignette dapat dimatikan dari panel gaya. Berkas HEIF memakai bitmap hasil pemrosesan yang sama dengan JPEG. Kegagalan kompresi HEIF beralih ke JPEG. RAW, Live dan resolusi sensor penuh memakai JPEG sebagai format foto utama.

Di video, permintaan kamera memakai template rekam, fokus berkelanjutan jika tersedia, metering AE, AWB otomatis serta anti banding yang dipilih pengguna bila didukung. Pengurangan noise dan edge mode memakai pilihan cepat yang diumumkan perangkat. Jika warna berubah ketika berpindah lensa, cek apakah ID sensor juga berubah. Perbedaan optik, karakter sensor, dan keputusan firmware bisa tetap terlihat.

## 08 · Orientasi, watermark dan penyimpanan

Matriks sensor memakai `SENSOR_ORIENTATION`, arah kamera dan rotasi layar. Untuk kamera belakang sudut relatif ialah orientasi sensor dikurangi rotasi layar, lalu dinormalisasi modulo 360°. Untuk kamera depan aplikasi menjumlahkan keduanya dan mencerminkan sumbu horizontal bila opsi cermin aktif.

1. `SurfaceTexture.getTransformMatrix` memberi transformasi buffer dari produsen. `QueueAxes` memisahkan rotasi dan pembalikan sumbu tanpa membuang inset atau crop yang diterapkan produsen.
2. `Geometry.frame` menukar dimensi pada putaran 90° dan 270°. Ia menghitung irisan bidang sensor yang dipakai pratinjau dan JPEG, lalu melakukan center crop sesuai rasio yang dipilih.
3. Vertex shader menghitung koordinat sampel kamera pada tiga titik segitiga. Interpolator GPU meneruskan koordinat ke fragment shader. Pemetaan yang sama dipakai terbalik untuk daerah fokus.
4. Eksportir JPEG menerapkan crop dan koreksi sensor sebelum menulis orientasi yang masih tersisa ke EXIF. Video potret disimpan pada ukuran encoder lanskap dengan putaran seperempat dan kompensasi pada metadata MP4. Video lanskap langsung memakai orientasi tekstur lanskap.

Buka **Pengaturan → Watermark**, lalu ketuk template. Pilih Leica Bar, Leica Chips, Leica Minimal, Reguler Kiri, Reguler Tengah, Jam & Lokasi, Check-In Biru, Check-In Hangat, Film 35mm, Film Cinema, Film Merah, Polaroid, Classic Bar atau Liquid Glass. Pada Liquid Glass, seret Tinggi, Lebar dan Kebulatan. Koordinat hanya muncul pada template lokasi saat izin dan posisi tersedia. Tulisan yang sudah tercetak pada piksel tetap terlihat meskipun metadata dihapus.

**LIVE** menyimpan potongan AVC tanpa suara dengan sisi panjang sekitar 960 piksel dan target 24 fps. Durasi 1,5–3,0 detik dapat disetel setiap 0,1 detik. Ketika buffer penuh, 3,0 detik mencakup sekitar 2,0 detik sebelum dan 1,0 detik sesudah rana. Jika baru diaktifkan, bagian sesudah rana diperpanjang. XMP menyimpan posisi rana sebenarnya. Buffer terkompresi dibatasi 8 MiB. Jika klip gagal, foto tetap disimpan. Stabilisasi Standar memilih OIS atau EIS yang tersedia. Super ditampilkan jika keduanya didukung dan meminta EIS untuk gerak. Firmware mengendalikan stabilisasi yang benar-benar dipakai.

MediaStore menerima file dengan status tertunda dan memublikasikannya setelah penulisan selesai. Apabila publikasi gagal, entri yang belum selesai dibersihkan. JPEG standar mendapat watermark bila dipilih. **FULL RES** menyimpan JPEG asli tanpa pemrosesan aplikasi, termasuk tanpa watermark dan LUT. DNG memuat data sensor dari kamera yang mendukung RAW. Motion menyisipkan klip singkat tanpa suara pada JPEG. Dukungan pemutaran Motion bergantung pada galeri.

## 09 · Video, stabilisasi dan waktu antarframe

### Format

`CameraFormats` mencocokkan ukuran dan durasi minimum stream PRIVATE dan SurfaceTexture, rentang AE dan dukungan kecepatan tinggi dengan masukan permukaan encoder perangkat keras H.264 atau HEVC. Profil perekam dan durasi minimum MediaRecorder bisa memperkuat temuan. 1080p berarti 1920 × 1080 pada 16:9.

AE tetap `[60, 60]` dipasang pada sesi dan permintaan berulang jika perangkat mendukungnya. Alternatifnya ialah sesi kecepatan tinggi 60 atau 120 fps dengan pemilihan frame, atau jalur sensor manual dengan periode 16,67 ms. Rentang AE variabel tidak cukup untuk mengaktifkan 60 fps. Saat cahaya redup bertahan sekitar 400 ms pada 60 fps atau ultra-wide, kompensasi otomatis menambah sekitar 0,36 EV selama kompensasi pengguna nol dan perangkat mendukungnya.

Aplikasi mengukur 20 interval `SENSOR_TIMESTAMP` setelah melewati beberapa frame awal. Setelah 1,8 detik, tiga jendela berturut-turut di bawah 54 fps memicu pemberitahuan sekali. Pengukuran ini tidak menurunkan target atau menghapus pilihan 60. Bila kamera menolak konfigurasi, aplikasi dapat mencoba jalur lain. Ketuk kembali 60 di Format untuk mencoba lagi. Bandingkan laju sensor dengan hasil MP4.

Jika ultra-wide hanya mendukung 30 fps, aplikasi memprioritaskan **1080p 30 fps** atau opsi terdekat yang tersedia dan menyimpan pilihan utama. Kembali ke 1× memulihkan format sebelum rekaman atau setelah klip selesai. Selama satu klip, ukuran dan target fps encoder tetap.

### Stabilisasi

| Kondisi awal | Permintaan otomatis |
|---|---|
| 720 atau 1080 hingga 30 fps | Prioritaskan EIS dan gunakan preview stabilization jika tersedia. |
| Di atas 1080 atau 30 fps | Prioritaskan OIS bila tersedia. Jika tidak ada OIS, coba EIS. |
| Hanya satu jenis stabilisasi | Gunakan jenis yang didukung. |
| Tidak ada dukungan | OFF. Tidak dilakukan stabilisasi buatan yang menambah crop. |

Saat meminta EIS, aplikasi menyerahkan pengendalian optik kepada firmware. Saat memilih OIS sendiri, aplikasi mematikan permintaan EIS. Pengontrol memeriksa metadata hasil setelah kamera berjalan. Jika kamera terus mengembalikan OFF selama sekitar satu detik dan ada pilihan kedua, pengontrol mencoba pilihan itu sekali. Ketuk AKSI untuk memilih secara manual. Bandingkan **Permintaan** dan **hasil** di Camera Info. Apabila metadata tidak dilaporkan, aktivitas stabilisasi tidak dapat dipastikan.

### Jalur frame SDR

Ketuk **Tandai** ketika merekam untuk menulis bab MP4. Buka di pemutar yang mendukung bab Nero `chpl`. Maksimum 254 penanda ditambah titik awal. Video tetap disimpan bila penanda gagal ditulis. HEVC yang ditolak saat penyiapan bisa beralih ke H.264.


- Kamera menghasilkan satu stream ke tekstur OES. Notifikasi yang menumpuk digabung agar GL memproses frame terbaru.
- Kamera mengirim gambar ke shader warna, lalu GPU mengirim hasil bersih ke encoder sebelum menambahkan kontrol layar. Pada jalur sensor manual, aplikasi membaca sampel kecil 96 × 54 untuk menyesuaikan ISO dan waktu rana.
- `FrameClock` memetakan waktu sensor ke waktu presentasi MP4. Ketika ID berubah, jam diselaraskan kembali tanpa memundurkan waktu. Selama jeda kamera, GPU mengirim frame bersih terakhir dengan blur dan sedikit pembesaran, lalu membaurkan gambar baru selama 145 ms. Efeknya bisa terlihat seperti gambar tertahan sesaat.
- Saat beban tinggi, pratinjau bisa dibatasi ke 30 fps. Laju otomatis karena suhu atau cahaya hanya berlaku pada pilihan di bawah 60 fps. Perlindungan suhu kritis tetap dapat menghentikan rekaman.
- **Camera Info / Debug** menunjukkan jumlah frame yang diajukan, perkiraan interval kosong sebelum encoder, dan riwayat ID fisik klip terakhir jika firmware menyediakannya. Angka ini perlu dibandingkan dengan timestamp MP4 karena encoder dan penyimpanan masih bisa memengaruhi hasil.

## 10 · Build, instalasi dan debugging

Gunakan Android Studio, JDK 17, SDK 35, Build Tools 35.0.0, Gradle Wrapper 8.9, Android Gradle Plugin 8.7.3 dan Kotlin 2.0.21. Buka direktori `Leica-ish` dari ZIP. Pustaka Rust sudah disertakan. NDK diperlukan bila ingin [membangunnya ulang](../rust/README.md). Gradle mengunduh dependensi saat build pertama bila belum tersimpan lokal.

```sh
./gradlew :app:clean :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb devices -l
adb install -r Leica-ish-v0.8.0-debug.apk
adb shell am start -n id.jristudio.leicaish/.MainActivity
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
| Instalasi | Periksa ID aplikasi dan sertifikat uji. Beri izin ulang dan periksa backend aktif di Camera Info / Debug. |
| Orientasi | Foto pola kotak dengan kamera belakang dan depan pada masing-masing arah. Bandingkan lingkaran, garis tepi, huruf dan posisi watermark pada JPEG. Ulangi untuk 3:4, 9:16, persegi dan Full. |
| Pergantian lensa | Pilih 1080p 30 fps, 16:9, SDR. Rekam 20 detik sambil berganti 1× → 0,6× → 1×, lalu ulangi dari 0,6×. Periksa jumlah berkas, ketepatan audio, bidang pandang, jeda, orientasi dan riwayat sensor. |
| Deteksi dan cache | Buka aplikasi setelah instalasi. Periksa urutan ultra lebar di Camera Info / Debug, lalu buka kembali untuk melihat status cache. Coba **Pindai ulang**. Bandingkan bidang pandang serta bagian gelap pada pratinjau dan foto. |
| Kelancaran | Uji 1080p 60 dan 4K 60 jika tersedia. Rekam satu menit dari terang ke redup dan kembali. Cocokkan pilihan, laju sensor dan timestamp MP4. Ulangi dengan laju otomatis aktif dan nonaktif. |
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
