package id.jristudio.leicaish.model

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Koordinat tampilan dan sensor sama-sama berasal dari kiri atas.
 * 'display' adalah Surface.ROTATION_* setelah diubah menjadi derajat.
 * Kamera depan dicerminkan di ruang tampilan, persis satu kali.
 */
fun relativeRotation(sensor: Int, display: Int, front: Boolean): Int =
    (sensor + (if (front) display else -display) + 360) % 360

// Rotasi yang belum tertanam di piksel setelah kompensasi Display.
// OrientationEventListener bergerak berlawanan tanda dengan Display.getRotation().
fun remainingRotation(device: Int, display: Int): Int = (device + display + 360) % 360

data class Pixels(val w: Int, val h: Int) {
    init { require(w > 0 && h > 0) }
    fun upright(angle: Int) = if (angle%180 == 0) this else Pixels(h,w)
    val aspect get() = w.toFloat()/h
    fun cropped(s: Span) = Pixels((w*s.x).roundToInt().coerceAtLeast(1),(h*s.y).roundToInt().coerceAtLeast(1))
}

data class Geometry(
    val sensor: Int, val front: Boolean, val preview: Pixels, val jpeg: Pixels, val active: Pixels
) {
    fun frame(display: Int, aspect: Float, mirror:Boolean = true): Framing {
        require(aspect.isFinite() && aspect > 0f)
        val angle = relativeRotation(sensor,display,front)
        val p = preview.upright(angle)
        val j = jpeg.upright(angle)
        val a = active.upright(angle).aspect
        // Setiap stream HAL sudah memiliki crop tengah terhadap active array.
        // Irisan harus diterapkan sebelum memilih rasio akhir agar FOV sama.
        val ps = cropSpan(a,p.aspect)
        val js = cropSpan(a,j.aspect)
        val both = Span(min(ps.x,js.x),min(ps.y,js.y))
        val fit = cropSpan(a*both.x/both.y,aspect)
        val shared = Span(both.x*fit.x,both.y*fit.y)
        fun local(bounds: Span) = Span((shared.x/bounds.x).coerceAtMost(1f),(shared.y/bounds.y).coerceAtMost(1f))
        return Framing(angle,front && mirror,shared,local(ps),local(js),p,j)
    }
}

data class Framing(
    val angle: Int, val front: Boolean, val sensorSpan: Span, val previewSpan: Span, val jpegSpan: Span,
    val preview: Pixels, val jpeg: Pixels
) {
    fun focus(x: Float,y: Float) = toSensor(x,y,sensorSpan,angle,front)
    fun matrix(crop: Span): FloatArray {
        val origin = toSensor(0f,0f,crop,angle,front)
        val x = toSensor(1f,0f,crop,angle,front)
        val y = toSensor(0f,1f,crop,angle,front)
        return floatArrayOf(
            x.x-origin.x,x.y-origin.y,0f,0f,
            y.x-origin.x,y.y-origin.y,0f,0f,
            0f,0f,1f,0f,
            origin.x,origin.y,0f,1f
        )
    }
}

/** Android menyimpan rotasi, mirror dan pembalikan Y BufferQueue di transform OES.
 * Faktorkan HANYA basis ortogonal bertanda (D4). Jangan membalik seluruh matriks,
 * karena translasi dan skala crop/alignment dari produsen harus tetap dipakai.
 * Matriks OpenGL column-major. Nilai keluaran dipakai ulang lintas frame.
 */
object QueueAxes {
    fun unrotate(st: FloatArray, out: FloatArray) {
        val swapped = abs(st[1])+abs(st[4]) > abs(st[0])+abs(st[5])
        fun sign(f: Float) = if (f < 0f) -1f else 1f
        val a = if (swapped) 0f else sign(st[0])
        val b = if (swapped) sign(st[4]) else 0f
        val c = if (swapped) sign(st[1]) else 0f
        val d = if (swapped) 0f else sign(st[5])
        // Q^-1 = Q^T di sekitar (0.5, 0.5).
        out.fill(0f)
        out[0]=a; out[1]=b
        out[4]=c; out[5]=d
        out[10]=1f
        out[12]=.5f*(1f-a-c)
        out[13]=.5f*(1f-b-d)
        out[15]=1f
    }
}

data class Shine(val x: Float = 0f, val y: Float = 0f)

/** Low-pass berbasis waktu. Laju event sensor boleh berubah saat hemat daya. */
class ShineFilter {
    private var last = 0L
    private var filtered = Shine()
    fun next(gx: Float, gy: Float, gz: Float, time: Long, display: Int): Shine {
        val lateral = when (display) { 90 -> -gy; 180 -> -gx; 270 -> gy; else -> gx }
        val target = Shine((lateral/4.5f).coerceIn(-1f,1f),(gz/6f).coerceIn(-1f,1f))
        val dt = ((time-last)/1e9f).coerceIn(0f,.5f)
        val k = if (last == 0L) 1f else 1f-kotlin.math.exp(-dt/.155f)
        last = time
        filtered = Shine(filtered.x+k*(target.x-filtered.x),filtered.y+k*(target.y-filtered.y))
        return filtered
    }
}
