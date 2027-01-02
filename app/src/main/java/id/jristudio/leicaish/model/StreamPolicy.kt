package id.jristudio.leicaish.model

import kotlin.math.*

object ProbePolicy {
    fun fresh(age:Long, found:Boolean)=age in 0L until if(found) 604_800_000L else 3_600_000L
}

enum class FastRoute { AE, BURST, SENSOR }
object StreamPolicy {
    fun candidates(ae:List<IntRange>, duration:Long, highSpeed:List<IntRange>, manual:Boolean, corroborated:Boolean=false):List<FastRoute> {
        val normal=ae.any { it.last==60 && it.first<=60 }
        val fast=duration in 1..17_050_000L
        val burst=highSpeed.any { it.first==it.last && it.last in 60..120 && it.last%60==0 }
        return buildList {
            if (normal && (fast || duration==0L || corroborated)) add(FastRoute.AE)
            if (burst) add(FastRoute.BURST)
            if ((fast || duration==0L && corroborated) && manual) add(FastRoute.SENSOR)
        }
    }

    fun ae60(ranges: List<IntRange>): IntRange? = ranges.filter { it.last==60 }.maxByOrNull { it.first }
    // Only an exact range can keep AE from choosing 30 in low light.
    fun lockedRoutes(ae:List<IntRange>, duration:Long, high:List<IntRange>, manual:Boolean, proof:Boolean) =
        candidates(ae.filter { it==60..60 },duration,high,manual,proof)
    fun allowReduction(auto:Boolean, spec:VideoSpec?, slow:Boolean) = auto && !slow && spec!=null && spec.fps<60
    fun minimumNs(texture:Long, privateStream:Long):Long = when {
        texture<=0 -> privateStream.coerceAtLeast(0)
        privateStream<=0 -> texture
        else -> min(texture,privateStream)
    }
    // Treat static camera metadata as a ranking hint. Some HALs report 33 ms for
    // every PRIVATE stream. Only an actual session failure can exhaust the routes.
    fun attempts60(ae:List<IntRange>, duration:Long, high:List<IntRange>, manual:Boolean, proof:Boolean) =
        (lockedRoutes(ae,duration,high,manual,proof) + FastRoute.AE).distinct()

    fun choose(list:List<VideoSpec>, wish:VideoSpec): VideoSpec? = when {
        wish in list -> wish
        wish.fps == 60 -> null // preview only, preserve the requested rate on every lens
        else -> Formats.nearest(list,wish)
    }

    // Camera2 feeds an OES texture. MediaRecorder receives a separate EGL surface.
    // The actual SurfaceTexture sizes take precedence over PRIVATE-only metadata.
    fun fhdInputs(textures:List<Pixels>, recorder:List<Pixels>):List<Pixels> {
        val common=recorder.toSet()
        return textures.distinct().filter {
            // Keep some alignment tolerance (e.g. 1920x1088). Do not turn a 720p
            // auxiliary into a native 1080p option. 4:3 is center-cropped by GL.
            it.w in 1600..4096 && it.h in 900..3072 && it.aspect in 1.25f..2.12f &&
                (it.w>=1920 && it.h>=1080 || abs(it.aspect-16f/9f)<.04f)
        }.sortedWith(compareBy<Pixels> {
            when {
                it.w==1920 && it.h==1080 && it in common -> 0
                it in common && abs(it.aspect-16f/9f)<.04f &&
                    it.w in 1856..1984 && it.h in 1040..1120 -> 1
                it.w==1920 && it.h==1080 -> 2
                it in common && it.w<=2560 && it.h<=1536 -> 3
                else -> 4
            }
        }.thenBy { abs(it.w-1920)+abs(it.h-1080)+abs(it.aspect-16f/9f)*540f })
    }

    fun gradeSize(cropped:Pixels, spec:VideoSpec?, portrait:Boolean):Pixels =
        if (spec?.quality==Quality.FHD && spec.gate==Gate.WIDE)
            Pixels(spec.width,spec.height).upright(if(portrait) 90 else 0)
        else cropped

    // The encoder stays 1080p. A 720p-only auxiliary can supply scaled input
    // while the file is running, but is never advertised as native 1080p.
    fun bridgeSource(formats:List<VideoSpec>) = formats.filter { it.fps==30 && it.gate==Gate.WIDE }
        .minByOrNull { abs(it.height-1080) }
    fun bridge(spec:VideoSpec?, main:List<VideoSpec>, auxiliary:List<VideoSpec>, restricted:Boolean):Boolean =
        !restricted && spec==VideoSpec() && spec in main && bridgeSource(auxiliary)!=null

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

/** A sensor reading is telemetry only. A slow window never vetoes a user-selected format. */
class RateMonitor {
    private var slowWindows=0
    private var warned=false
    fun reset(){ slowWindows=0; warned=false }
    fun sample(elapsedMs:Long, fps:Float):Boolean {
        if (elapsedMs<1800 || fps>=54f) { slowWindows=0; return false }
        if (warned || ++slowWindows<3) return false
        warned=true
        return true
    }
}

// One replaceable sample, and at most one scheduled drain on the camera thread.
class ZoomMailbox {
    private var sample:Float?=null
    @Synchronized fun offer(value:Float):Boolean {
        val schedule=sample==null
        sample=value
        return schedule
    }
    @Synchronized fun take():Float? = sample.also { sample=null }
}

class TickGate {
    private var last=-1000L
    fun accept(now:Long,major:Boolean):Boolean {
        if(now-last < (if(major) 36L else 58L)) return false
        last=now
        return true
    }
}

/** Limit Camera2 submissions without rounding 90 Hz displays down to 45 requests/s.
 * Keep the fractional part of a period, discard missed slots after a stall, and
 * always deliver the last point of a gesture. Called only on the camera thread. */
class ZoomCadence {
    private var deadline=0L
    private var interval=0L
    fun reset() { deadline=0L }
    fun accept(now:Long, fps:Int, finalPoint:Boolean):Boolean {
        val period=1_000_000_000L/fps.coerceIn(24,60)
        if (finalPoint || interval!=period || deadline==0L || now>=deadline+period || now<deadline-period) {
            interval=period
            deadline=now+period
            return true
        }
        if (now+500_000L<deadline) return false
        deadline+=period
        return true
    }
}
