package id.jristudio.leicaish.model

import java.util.Locale
import kotlin.math.*

fun deviceName(brand: String?, model: String?): String {
    fun clean(s: String?) = s.orEmpty().trim().replace(Regex("\\s+"), " ")
        .takeUnless { it.equals("unknown",true) }.orEmpty()
    val b = clean(brand).let {
        if (it.length <= 4) it.uppercase(Locale.ROOT) else it.lowercase(Locale.ROOT).replaceFirstChar(Char::titlecase)
    }
    val m = clean(model)
    if (b.isBlank()) return m.ifBlank { "Android" }
    if (b.equals(m,true)) return b
    if (m.startsWith("$b ",true)) return b + m.drop(b.length)
    return "$b $m".trim()
}

data class ZoomBounds(val low: Float, val high: Float) {
    init { require(low>0 && high>=low) }
    fun contains(value: Float) = value in low..high
    fun clamp(value: Float) = value.coerceIn(low,high)
}

object Optics {
    // A known telephoto changes the transition, never the truth of which sensor delivered the frame.
    fun physicalStop(ratio: Float): Float {
        val rounded = (ratio*10).roundToInt()/10f
        return listOf(2f,3f,5f,10f).firstOrNull { abs(it-ratio) <= .065f*it } ?: rounded
    }
    fun keys(ultra: Float, tele: List<Float>): List<Float> {
        val labels = mutableListOf(ultra,1f,2f,3f,5f)
        for (stop in tele.sorted()) {
            if (stop < 1.45f || labels.any { abs(it-stop) < .04f }) continue
            val near = (2..4).minBy { abs(labels[it] - stop) }
            if (abs(stop-labels[near]) < .14f*stop) labels[near]=stop
            else if (labels.size<7) labels.add(stop)
        }
        return labels.distinct().sorted()
    }
    fun ease(from: Float, to: Float, progress: Float): Float {
        if (progress<=0f) return from
        if (progress>=1f) return to
        val smooth=progress*progress*(3-2*progress)
        return exp(ln(from)+(ln(to)-ln(from))*smooth)
    }
    fun isCropTap(from: Float, to: Float, tele: List<Float>) =
        to>=1f && from>=1f && abs(ln(to/from))>.05f && tele.none { abs(it-to)<.04f }
    fun duringClip(main: Boolean, ratioMin: Float?, startScale: Float, localMax: Float): ZoomBounds {
        val low=if (main) ratioMin?.takeIf { it>0 && it<1 } ?: 1f else startScale
        return ZoomBounds(low, max(low, if(main) localMax else startScale*localMax))
    }
}

fun preferredStabilizer(available: List<Stabilizer>, spec: VideoSpec?): Stabilizer {
    if (spec==null) return Stabilizer.OFF
    val highLoad=spec.fps>30 || spec.height>1080
    return when {
        highLoad && Stabilizer.OIS in available -> Stabilizer.OIS
        Stabilizer.EIS in available -> Stabilizer.EIS
        Stabilizer.OIS in available -> Stabilizer.OIS
        else -> Stabilizer.OFF
    }
}

/** Anchor camera timestamps once to the recorder clock. Jitter in GL scheduling must not
 * change the presentation cadence. Preserve true gaps for A/V sync. */
class FrameClock(private val fps: Int) {
    private val step=1_000_000_000L/fps
    private var anchor=Long.MIN_VALUE
    private var base=0L
    private var lastSource=0L
    private var last=-1L
    private var lastNow=0L
    var frames=0L; private set
    var missed=0L; private set
    // A different camera can use a different timestamp timebase.
    fun rebase() { anchor=Long.MIN_VALUE; lastSource=Long.MIN_VALUE }
    fun presentation(timestamp: Long, now: Long): Long? {
        val source=timestamp.takeIf { it>0 } ?: now
        if (source==lastSource && frames>0) return null
        if (anchor==Long.MIN_VALUE || source<lastSource || abs((source-lastSource)-(now-lastNow))>500_000_000L) {
            anchor=source
            base=if (frames==0L) now else max(last+step,now)
        }
        lastNow=now
        lastSource=source
        val frame=((source-anchor+step/5)/step)
        val pts=base + frame*1_000_000_000L/fps
        if (pts<=last) return null
        if (frames>0L) missed+=max(0L,(pts-last+step/2)/step-1)
        frames++
        last=pts
        return pts
    }
}
