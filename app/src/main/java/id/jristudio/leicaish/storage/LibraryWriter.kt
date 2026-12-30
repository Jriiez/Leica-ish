package id.jristudio.leicaish.storage

import android.content.ContentValues
import android.content.Context
import android.location.Location
import androidx.heifwriter.HeifWriter
import android.graphics.*
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.DngCreator
import android.hardware.camera2.TotalCaptureResult
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.exifinterface.media.ExifInterface as Exif
import id.jristudio.leicaish.gpu.PhotoGpu
import id.jristudio.leicaish.model.*
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class Shot(
    val scene: Scene, val device: Int, val mark: Boolean,
    val motion: CompletableFuture<File?>? = null,
    val time: Long = System.currentTimeMillis(),
    val options:StudioOptions=StudioOptions(), val gps:Location?=null
) {
    val residual = remainingRotation(device,scene.display)
    val base: String = "Leica-ish_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(Date(time))
}
data class RawPlane(val data: ByteBuffer, val width: Int, val height: Int, val timestamp: Long)
data class Saved(val uri: Uri, val type: String, val thumb: Bitmap?)

private fun exifAngle(deg: Int, mirror: Boolean = false): Int = when (deg) {
    90 -> if (mirror) Exif.ORIENTATION_TRANSPOSE else Exif.ORIENTATION_ROTATE_90
    180 -> if (mirror) Exif.ORIENTATION_FLIP_VERTICAL else Exif.ORIENTATION_ROTATE_180
    270 -> if (mirror) Exif.ORIENTATION_TRANSVERSE else Exif.ORIENTATION_ROTATE_270
    else -> if (mirror) Exif.ORIENTATION_FLIP_HORIZONTAL else Exif.ORIENTATION_NORMAL
}

class LibraryWriter(
    private val app: Context, private val message: (String) -> Unit,
    private val saved: (Saved) -> Unit
) {
    private val resolver = app.contentResolver
    companion object {
        private val io = Executors.newSingleThreadExecutor { Thread(it,"Glass-Export") }
    }

    private fun publish(name: String, mime: String, write: (OutputStream) -> Unit): Uri {
        val video = mime.startsWith("video")
        val table = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME,name)
            put(MediaStore.MediaColumns.MIME_TYPE,mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH,"DCIM/Leica-ish")
            put(MediaStore.MediaColumns.IS_PENDING,1)
        }
        val uri = checkNotNull(resolver.insert(table,values)) { "MediaStore menolak file" }
        try {
            checkNotNull(resolver.openOutputStream(uri,"w")).buffered().use(write)
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING,0)
            check(resolver.update(uri,values,null,null) == 1)
            return uri
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri,null,null) }
            throw e
        }
    }
    private fun announce(uri: Uri, type: String) {
        val thumbnail = runCatching { resolver.loadThumbnail(uri,android.util.Size(224,224),null) }.getOrNull()
        saved(Saved(uri,type,thumbnail))
    }
    fun last(uri: Uri) {
        io.execute { runCatching { resolver.getType(uri)?.let { announce(uri,it) } } }
    }
    fun video(file: File, markers:List<Long>, finished: () -> Unit) = io.execute {
        try {
            if (markers.isNotEmpty() && !runCatching { Chapters.add(file,markers) }.getOrDefault(false))
                message("Penanda tidak didukung pada berkas ini")
            val uri = publish("Leica-ish_${System.currentTimeMillis()}.mp4","video/mp4") { out ->
                file.inputStream().use { it.copyTo(out) }
            }
            announce(uri,"video/mp4")
            message("Video tersimpan")
        } catch (e: Exception) {
            message("Video gagal disimpan. ${e.message}")
        } finally {
            file.delete()
            finished()
        }
    }

    fun photo(shot: Shot, frames: List<StillFrame>, geometry: Geometry,
              raw: RawPlane?, result: TotalCaptureResult?, chars: CameraCharacteristics,
              finished: () -> Unit) = io.execute {
        val sensor = geometry.sensor
        val front = geometry.front
        val framing = geometry.frame(shot.scene.display,shot.scene.aspect,shot.scene.mirror)
        var movie: File? = null
        var temp: File? = null
        try {
            val file = File.createTempFile("tone_",".jpg",app.cacheDir)
            temp = file
            val jpeg = frames.first().data.jpeg()
            var asHeif=false
            var used=1
            var usedShort=false
            val native = runCatching { Exif(jpeg.inputStream()) }.getOrNull()
            val processed = !shot.scene.nativeJpeg && runCatching {
                val fusion=runCatching { PhotoGpu.apply(app,jpeg,framing,shot.scene,frames.drop(1)) }
                    .getOrElse {
                        if (frames.size==1) throw it
                        Log.w("GlassExport","Gabungan dilewati, memakai foto acuan",it)
                        PhotoGpu.apply(app,jpeg,framing,shot.scene,emptyList())
                    }
                used=fusion.used
                usedShort=fusion.usedShort
                val out=fusion.bitmap
                try {
                    if (shot.mark) watermark(out,shot)
                    if (shot.options.heif && shot.motion==null && raw==null) {
                        asHeif=runCatching { writeHeif(file,out,shot,native) }.onFailure {
                            Log.w("GlassExport","HEIF",it)
                            message("Encoder HEIF menolak gambar. Memakai JPEG.")
                        }.isSuccess
                    }
                    if(!asHeif) file.outputStream().use { check(out.compress(Bitmap.CompressFormat.JPEG,shot.options.quality,it)) }
                } finally { out.recycle() }
            }.onFailure { Log.w("GlassExport","Fallback JPEG",it) }.isSuccess
            val geometryOnly = !shot.scene.nativeJpeg && !processed && runCatching {
                renderFallback(file,jpeg,framing,shot)
            }.onFailure { Log.w("GlassExport","Fallback geometri",it) }.isSuccess
            if (!processed && !geometryOnly) file.writeBytes(jpeg)
            if (asHeif) {
                val uri=publish(shot.base+".heic","image/heic") { stream ->
                    file.inputStream().use { it.copyTo(stream) }
                }
                announce(uri,"image/heic")
                message(if(used>1) "HEIF tersimpan · $used foto digabung" else "HEIF tersimpan")
                return@execute
            }
            val exif = Exif(file)
            shot.gps?.let { exif.setGpsInfo(it) }
            listOf(Exif.TAG_MAKE,Exif.TAG_MODEL,Exif.TAG_FOCAL_LENGTH,Exif.TAG_EXPOSURE_TIME,
                Exif.TAG_F_NUMBER,Exif.TAG_PHOTOGRAPHIC_SENSITIVITY,Exif.TAG_FLASH,
                Exif.TAG_WHITE_BALANCE,Exif.TAG_EXPOSURE_BIAS_VALUE).forEach { key ->
                native?.getAttribute(key)?.let { exif.setAttribute(key,it) }
            }
            val date = SimpleDateFormat("yyyy:MM:dd HH:mm:ss",Locale.US).format(Date(shot.time))
            exif.setAttribute(Exif.TAG_DATETIME_ORIGINAL,date)
            exif.setAttribute(Exif.TAG_DATETIME,date)
            exif.setAttribute(Exif.TAG_MODEL,native?.getAttribute(Exif.TAG_MODEL) ?: Build.MODEL)
            exif.setAttribute(Exif.TAG_SOFTWARE,if (processed) "Leica-ish / ${shot.scene.grade.look.label}" else "Leica-ish / HAL")
            if (frames.size>1 || shot.scene.grade.night) {
                exif.setAttribute(Exif.TAG_IMAGE_DESCRIPTION,"Leica-ish 0.7.0 | frames $used/${frames.size} | short $usedShort")
            }
            val angle = if (processed || geometryOnly) exifAngle(shot.residual)
                        else exifAngle(jpegRotation(sensor,shot.device,front),front && shot.scene.mirror)
            exif.setAttribute(Exif.TAG_ORIENTATION,angle.toString())
            exif.saveAttributes()
            movie = runCatching { shot.motion?.get(4,TimeUnit.SECONDS) }.getOrNull()
            val mp = movie?.takeIf { processed && it.length() > 0 }
            val name = shot.base + if (mp != null) "_MP.jpg" else ".jpg"
            val uri = publish(name,"image/jpeg") { out ->
                file.inputStream().use { jpg ->
                    if (mp == null) jpg.copyTo(out)
                    else mp.inputStream().use { clip -> MotionPhoto.write(jpg,clip,mp.length(),out) }
                }
            }
            announce(uri,"image/jpeg")
            when {
                shot.scene.nativeJpeg -> message("JPEG resolusi penuh dari kamera tersimpan")
                geometryOnly -> message("Foto disimpan dengan crop yang sama, tanpa profil warna. Periksa GPU.")
                !processed -> message("JPEG asli tersimpan tanpa gaya dan crop. Periksa GPU.")
                shot.motion != null && mp == null -> message("Klip tidak tersedia. Foto tersimpan.")
                mp != null -> message("Foto Motion tersimpan")
                used>1 -> message("$used foto digabung"+if (usedShort) " · sorotan dilindungi" else "")
                frames.size>1 || shot.scene.grade.night -> message("Satu foto tersimpan. Frame tambahan tidak tersedia atau kurang selaras.")
            }
            if (raw != null && result != null) {
                runCatching {
                    publish(shot.base+".dng","image/x-adobe-dng") { out ->
                        DngCreator(chars,result).use { dng ->
                            shot.gps?.let { dng.setLocation(it) }
                            dng.setOrientation(exifAngle(jpegRotation(sensor,shot.device,front),front && shot.scene.mirror))
                            dng.writeByteBuffer(out,android.util.Size(raw.width,raw.height),raw.data,0)
                        }
                    }
                }.onSuccess { message("JPEG dan DNG tersimpan") }
                 .onFailure { message("JPEG tersimpan. DNG gagal. ${it.message}") }
            }
            Log.i("GlassExport","Selesai dalam ${System.currentTimeMillis()-shot.time} ms")
        } catch (error: Throwable) {
            Log.e("GlassExport","save",error)
            message("Gagal menyimpan foto. Periksa ruang kosong dan izin kamera.")
        } finally {
            temp?.delete()
            movie?.delete()
            if (movie == null) shot.motion?.thenAccept { it?.delete() }
            finished()
        }
    }

    /** Jika ekspor EGL gagal, balikkan pemetaan UV yang sama ke matriks Canvas.
     * Resolusi turun hanya jika memori GPU tidak tersedia.
     */
    private fun renderFallback(file: File,jpeg: ByteArray,f: Framing,shot: Shot) {
        val options = BitmapFactory.Options().apply { inSampleSize = 2 }
        val input = checkNotNull(BitmapFactory.decodeByteArray(jpeg,0,jpeg.size,options))
        val dims = Pixels(input.width,input.height).upright(f.angle)
        val size = dims.cropped(f.jpegSpan)
        val output = Bitmap.createBitmap(size.w,size.h,Bitmap.Config.ARGB_8888)
        try {
            val m = f.matrix(f.jpegSpan)
            val w = input.width.toFloat()
            val h = input.height.toFloat()
            val sample = Matrix().apply {
                setValues(floatArrayOf(
                    m[0]*w/size.w,m[4]*w/size.h,m[12]*w,
                    m[1]*h/size.w,m[5]*h/size.h,m[13]*h,0f,0f,1f))
            }
            val draw = Matrix()
            check(sample.invert(draw))
            Canvas(output).drawBitmap(input,draw,Paint(Paint.FILTER_BITMAP_FLAG))
            if (shot.mark) watermark(output,shot)
            file.outputStream().use { check(output.compress(Bitmap.CompressFormat.JPEG,shot.options.quality,it)) }
        } finally { input.recycle(); output.recycle() }
    }
    private fun writeHeif(file:File, bitmap:Bitmap, shot:Shot, source:Exif?) {
        // Build a small standalone EXIF segment. The full photo never passes through a JPEG re-encode.
        val mini=Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888)
        try {
            file.outputStream().use { check(mini.compress(Bitmap.CompressFormat.JPEG,85,it)) }
        } finally { mini.recycle() }
        val e=Exif(file)
        e.setAttribute(Exif.TAG_MAKE,Build.MANUFACTURER)
        e.setAttribute(Exif.TAG_MODEL,Build.MODEL)
        e.setAttribute(Exif.TAG_SOFTWARE,"Leica-ish / ${shot.scene.grade.look.label}")
        e.setAttribute(Exif.TAG_DATETIME_ORIGINAL,SimpleDateFormat("yyyy:MM:dd HH:mm:ss",Locale.US).format(Date(shot.time)))
        e.setAttribute(Exif.TAG_IMAGE_WIDTH,bitmap.width.toString())
        e.setAttribute(Exif.TAG_IMAGE_LENGTH,bitmap.height.toString())
        listOf(Exif.TAG_EXPOSURE_TIME,Exif.TAG_F_NUMBER,Exif.TAG_PHOTOGRAPHIC_SENSITIVITY,Exif.TAG_FOCAL_LENGTH)
            .forEach { key -> source?.getAttribute(key)?.let { e.setAttribute(key,it) } }
        shot.gps?.let { e.setGpsInfo(it) }
        e.saveAttributes()
        val data=file.readBytes()
        val i=(2..data.size-10).first { data[it]==0xff.toByte() && data[it+1]==0xe1.toByte() &&
            data[it+4]==69.toByte() && data[it+5]==120.toByte() }
        val count=((data[i+2].toInt() and 255)*256+(data[i+3].toInt() and 255))-2
        val writer=HeifWriter.Builder(file.absolutePath,bitmap.width,bitmap.height,HeifWriter.INPUT_MODE_BITMAP)
            .setQuality(shot.options.quality).setRotation(shot.residual).setMaxImages(1).build()
        writer.use {
            writer.start()
            writer.addExifData(0,data,i+4,count)
            writer.addBitmap(bitmap)
            writer.stop(9000)
        }
        check(file.length()>0)
    }

    private fun watermark(out: Bitmap, shot: Shot) {
        val canvas = Canvas(out)
        canvas.translate(out.width*.5f,out.height*.5f)
        canvas.rotate(-shot.residual.toFloat())
        val w = if (shot.residual%180 == 0) out.width.toFloat() else out.height.toFloat()
        val h = if (shot.residual%180 == 0) out.height.toFloat() else out.width.toFloat()
        canvas.translate(-w*.5f,-h*.5f)
        val unit = minOf(w,h) / 100f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 2.45f*unit
            typeface = Typeface.create("sans-serif-medium",Typeface.NORMAL)
            setShadowLayer(.3f*unit,0f,.1f*unit,Color.BLACK)
        }
        val label = "${deviceName(Build.BRAND, Build.MODEL)}   /   ${shot.scene.grade.look.label}"
        val maxWidth = w - 9.6f * unit
        val measured = paint.measureText(label)
        if (measured > maxWidth) paint.textSize *= maxWidth / measured
        canvas.drawText(label,4.8f*unit,h-3.6f*unit,paint)
        paint.color = Color.rgb(218,46,48)
        canvas.drawCircle(unit*3f,h-4.5f*unit,.85f*unit,paint)
    }
}
