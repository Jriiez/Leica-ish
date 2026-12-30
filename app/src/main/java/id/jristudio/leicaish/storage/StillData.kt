package id.jristudio.leicaish.storage

import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.Image
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/** Simpan salinan sebelum ImageReader ditutup. Konversi dijalankan oleh Glass-Export. */
class StillData private constructor(private val bytes: ByteArray, private val width: Int, private val height: Int) {
    fun jpeg(): ByteArray {
        if (width == 0) return bytes
        val stream = ByteArrayOutputStream()
        check(YuvImage(bytes,ImageFormat.NV21,width,height,null)
            .compressToJpeg(Rect(0,0,width,height),98,stream))
        return stream.toByteArray()
    }

    companion object {
        fun read(image: Image): StillData {
            if (image.format == ImageFormat.JPEG) {
                val b = image.planes[0].buffer
                return StillData(ByteArray(b.remaining()).also { b.get(it) },0,0)
            }
            require(image.format == ImageFormat.YUV_420_888)
            val w = image.width
            val h = image.height
            require(w%2 == 0 && h%2 == 0)
            val bytes = ByteArray(w*h*3/2)
            for (i in 0..2) {
                val plane = image.planes[i]
                copyPlane(plane.buffer,plane.rowStride,plane.pixelStride,
                    if (i==0) w else w/2, if (i==0) h else h/2,
                    bytes,when (i) {0 -> 0; 1 -> w*h+1; else -> w*h},if (i==0) 1 else 2)
            }
            return StillData(bytes,w,h)
        }

        internal fun copyPlane(src: ByteBuffer,rowStride: Int,pixelStride: Int,w: Int,h: Int,
                               dst: ByteArray,offset: Int,step: Int) {
            require(w>0 && h>0 && pixelStride>0 && rowStride>(w-1L)*pixelStride)
            require((h-1L)*rowStride+(w-1L)*pixelStride<src.remaining())
            require(offset>=0 && step in 1..2 && offset+(w.toLong()*h-1)*step<dst.size)
            if (NativePlanes.tryCopy(src,rowStride,pixelStride,w,h,dst,offset,step)) return
            val buffer = src.duplicate()
            val base = buffer.position()
            var index = offset
            val row = if (step==1 && pixelStride==1) ByteArray(0) else ByteArray((w-1)*pixelStride+1)
            for (y in 0 until h) {
                buffer.position(base+y*rowStride)
                if (step == 1 && pixelStride == 1) {
                    buffer.get(dst,index,w)
                    index += w
                } else {
                    buffer.get(row)
                    for (x in 0 until w) {
                        dst[index] = row[x*pixelStride]
                        index += step
                    }
                }
            }
        }
    }
}

data class StillFrame(val data: StillData, val timestamp: Long, val bracket: Boolean)
