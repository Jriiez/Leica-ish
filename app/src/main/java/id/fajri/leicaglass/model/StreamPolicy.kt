package id.fajri.leicaglass.model

import kotlin.math.*

object ProbePolicy {
    fun fresh(age:Long, found:Boolean)=age in 0L until if(found) 604_800_000L else 3_600_000L
}

enum class FastRoute { AE, BURST, SENSOR }
object StreamPolicy {
    fun candidates(ae:List<IntRange>, duration:Long, highSpeed:List<IntRange>, manual:Boolean):List<FastRoute> {
        val normal=ae.any { it.last==60 && it.first<=60 }
        val fast=duration in 1..16_850_000L
        val burst=highSpeed.any { it.first==it.last && it.last in 60..120 && it.last%60==0 }
        return buildList {
            if (normal && (fast || duration==0L)) add(FastRoute.AE)
            if (burst) add(FastRoute.BURST)
            if (fast && manual) add(FastRoute.SENSOR)
        }
    }

    fun choose(list:List<VideoSpec>, wish:VideoSpec, ultra:Boolean): VideoSpec? {
        if (wish in list) return wish
        if (ultra && wish.fps==60 && list.none { it.fps==60 && it.quality>=Quality.FHD })
            return Formats.fallback(list) ?: Formats.nearest(list,wish)
        return Formats.nearest(list,wish)
    }

    fun bridge(spec:VideoSpec?, main:List<VideoSpec>, auxiliary:List<VideoSpec>, restricted:Boolean):Boolean =
        !restricted && spec==VideoSpec() && spec in main && spec in auxiliary

    // Exposure product from the last metered frame is preserved within ISO limits.
    fun exposure(product:Double, minNs:Long, maxNs:Long, minIso:Int, maxIso:Int):Pair<Long,Int> {
        val upper=min(16_000_000L,maxNs).coerceAtLeast(minNs)
        val shutter=(product/minIso.coerceAtLeast(1)).roundToLong().coerceIn(minNs,upper)
        return shutter to (product/shutter).roundToInt().coerceIn(minIso,maxIso)
    }
}

/** Sample sensor timestamps after warm-up, independently of UI / EGL throughput. */
class SensorCadence {
    private var first=0L
    private var previous=0L
    private var n=0
    fun reset() { first=0L; previous=0L; n=0 }
    fun add(timestamp:Long):Float? {
        if (timestamp<=0 || timestamp==previous) return null
        if (timestamp<previous) reset()
        previous=timestamp
        ++n
        if (n==6) first=timestamp
        if (n<26) return null
        val rate=20_000_000_000f/(timestamp-first)
        reset()
        return rate
    }
}
