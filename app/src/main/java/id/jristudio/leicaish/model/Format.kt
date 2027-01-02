package id.jristudio.leicaish.model

import kotlin.math.*

enum class Quality(val label: String, val short: String, val lines: Int, val mbps: Int) {
    HD("720p","720",720,7), FHD("1080p","1080",1080,15),
    QHD("2K","2K",1440,25), UHD("4K","4K",2160,48)
}
enum class Gate(val label: String) { WIDE("16:9"), FULL("4:3 FULL") }
enum class Stabilizer(val label:String) {
    OFF("Mati"), EIS("EIS Standar"), OIS("OIS"), SUPER("Super")
}

data class VideoSpec(val quality: Quality = Quality.FHD, val fps: Int = 30, val gate: Gate = Gate.WIDE) {
    val height get() = quality.lines
    val width get() = if (gate == Gate.FULL) height*4/3 else height*16/9
    val aspect get() = height.toFloat()/width
    val bitrate get() = quality.mbps * (if (fps > 30) 1_500_000 else 1_000_000)
    val title get() = "$width × $height · $fps fps"
}

data class Features(
    val videos: List<VideoSpec> = emptyList(),
    val camera8k: Boolean = false, val tenBit: Boolean = false,
    val stabilizers: List<Stabilizer> = listOf(Stabilizer.OFF),
    val hdr: Boolean = false, val night: Boolean = false, val macro: Boolean = false,
    val autoFocus: Boolean = false, val fullMp: Int = 0,
    val wideMm: Float = 26f, val ultraMm: Float = 16f,
    val ultraStop: Float = .6f, val tele: List<Float> = emptyList(),
    val recordBounds: ZoomBounds? = null, val colors: String = "SDR",
    val previewEis: Boolean = false, val manual: Boolean = false,
    val heif:Boolean=false, val needsHevc:List<VideoSpec> = emptyList(), val hevc:List<VideoSpec> = emptyList(), val hdrPlus:List<VideoSpec> = emptyList(),
    val faceFocus:Boolean=false, val banding:List<Band> = emptyList()
) {
    fun equivalent(zoom: Float): Int = (when {
        zoom <= ultraStop -> ultraMm
        zoom < 1f -> ultraMm + (wideMm-ultraMm)*(zoom-ultraStop)/(1f-ultraStop).coerceAtLeast(.01f)
        else -> wideMm * zoom
    }).roundToInt()
}

object Formats {
    val rates = listOf(24,30,60)
    val candidates = Gate.entries.flatMap { gate ->
        Quality.entries.flatMap { quality -> rates.map { VideoSpec(quality,it,gate) } }
    }
    fun compatible(spec: VideoSpec, source: Pixels, nanos: Long, ranges: List<IntRange>): Boolean {
        if (source.w < spec.width || source.h < spec.height) return false
        if (abs(source.aspect - spec.width.toFloat()/spec.height) > .008f) return false
        if (spec.fps > 30 && nanos <= 0) return false
        if (nanos > 0 && nanos > 1_005_000_000L/spec.fps) return false
        return ranges.any { spec.fps in it && (it.last == spec.fps || spec.fps == 24 && it.last == 30) }
    }
    fun nearest(available: List<VideoSpec>, wish: VideoSpec): VideoSpec? = available.minByOrNull {
        (if (it.gate != wish.gate) 100 else 0) +
        abs(it.quality.ordinal - wish.quality.ordinal)*10 +
        (if (it.quality > wish.quality) 2 else 0) +
        when(it.fps) { wish.fps -> 0; 30 -> 1; 24 -> 2; else -> 3 }
    }
    fun fallback(available: List<VideoSpec>): VideoSpec? =
        nearest(available.filter { it.quality <= Quality.FHD && it.fps <= 30 },VideoSpec())
}

object Dial {
    val keys = listOf(.6f,1f,2f,3f,5f)
    fun position(ratio: Float) = ln(ratio)*.85f
    fun fromDrag(start: Float, deltaPx: Float, radius: Float, minimum: Float, maximum: Float) =
        exp((position(start)-deltaPx/max(radius,1f))/.85f).coerceIn(minimum,maximum)
    fun nearest(z: Float, stops: List<Float> = keys) = stops.minBy { abs(position(z)-position(it)) }
    fun snap(z: Float, stops: List<Float> = keys): Float {
        val stop = nearest(z,stops)
        return if (abs(position(z)-position(stop)) <= .016f) stop else z
    }
}

/** Stable time grid. A 30 Hz source can feed a 24 Hz recording without collapsing to 15 Hz. */
class Pacer(private val rate: Int) {
    private var next = 0L
    private val step = 1_000_000_000L/rate
    fun accept(now: Long): Boolean {
        if (next == 0L || now-next > step*3) next=now
        if (now < next-step/5) return false
        do { next += step } while (next <= now-step/5)
        return true
    }
}
