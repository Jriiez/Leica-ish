package id.jristudio.leicaish.model

import kotlin.math.*

data class Exposure(val nanos: Long, val iso: Int) {
    val product get()=nanos.toDouble()*iso
    val valid get()=nanos>0 && iso>0
}
data class CaptureLimits(val nanos: LongRange, val iso: IntRange, val maxDuration: Long)
data class ShotStep(val exposure: Exposure?=null, val bracket: Boolean=false)
data class BurstPlan(val steps: List<ShotStep>) {
    val manual get()=steps.first().exposure!=null
    fun automatic() = BurstPlan(steps.filterNot { it.bracket }.map { ShotStep() })

    companion object {
        val single=BurstPlan(listOf(ShotStep()))
        /** Trade gain for shutter time, bounded by movement, focal ratio and sensor limits. */
        fun plan(night: Boolean, meter: Exposure, limits: CaptureLimits?, zoom: Float,
                 angularSpeed: Float, constrained: Boolean, eligible: Boolean): BurstPlan {
            if (!eligible) return single
            val moving=angularSpeed>.18f
            val count=when {
                night && (constrained || moving) -> 3
                night -> 4
                !constrained && meter.iso>=640 && !moving -> 3
                else -> 1
            }
            if (!night || limits==null || !meter.valid || limits.iso.isEmpty() || limits.nanos.isEmpty())
                return BurstPlan(List(count) { ShotStep() })
            val maxDuration=min(limits.maxDuration,limits.nanos.last)
            if (maxDuration<limits.nanos.first) return BurstPlan(List(count) { ShotStep() })
            val safeTime=when {
                moving -> 16_666_667L
                angularSpeed>.045f -> 33_333_333L
                else -> 80_000_000L
            }
            val maxTime=(safeTime / max(1f,zoom)).toLong().coerceIn(limits.nanos.first,maxDuration)
            val desired=meter.product*if (moving) 1.0 else 1.23
            // Do not lengthen the shutter needlessly in bright scenes.
            val preferredIso=max(limits.iso.first,min(meter.iso,320))
            val shutter=(desired/preferredIso).roundToLong().coerceIn(limits.nanos.first,maxTime)
            val iso=(desired/shutter).roundToLong().coerceIn(limits.iso.first.toLong(),limits.iso.last.toLong()).toInt()
            val main=Exposure(shutter,iso)
            val shortTime=max(limits.nanos.first,shutter/4)
            return BurstPlan(buildList {
                repeat(count) { add(ShotStep(main)) }
                if (!moving && !constrained && shortTime<=shutter/2)
                    add(ShotStep(Exposure(shortTime,iso),true))
            })
        }
    }
}

data class Shift(val x: Int, val y: Int, val gain: Float, val error: Float)

/** Estimate global translation on a coarse image, refine on native samples.
 * A robust loss limits the contribution of moving regions and bright lights. */
class Luma(val w: Int, val h: Int, val bytes: ByteArray) {
    init { require(w>0 && h>0 && bytes.size==w*h) }
    private operator fun get(i: Int) = bytes[i].toInt() and 255
    private fun smaller(): Luma {
        val halfW=w/2
        val halfH=h/2
        val pixels=ByteArray(halfW*halfH)
        var dst=0
        for (row in 0 until halfH) {
            var i=2*row*w
            repeat(halfW) {
                pixels[dst++]=((get(i)+get(i+1)+get(i+w)+get(i+w+1)+2)/4).toByte()
                i+=2
            }
        }
        return Luma(halfW,halfH,pixels)
    }
    private val half by lazy { smaller() }

    fun register(next: Luma, short: Boolean): Shift? {
        require(next.w==w && next.h==h)
        if (min(w,h)<32) return null
        // Median ratio on a blurred level approximates the camera's JPEG response.
        var a=this
        var b=next
        while (min(a.w,a.h)>=192) { a=a.half; b=b.half }
        val ratios=ArrayList<Float>()
        for (i in a.bytes.indices step 11) {
            val x=a[i]
            val y=b[i]
            if (x in 15..232 && y in 7..243) ratios.add(x.toFloat()/y)
        }
        ratios.sort()
        val gain=if (ratios.size>25) ratios[ratios.size/2] else if (short) 1.85f else 1f
        if (short && gain !in 1.05f..4.8f || !short && gain !in .79f..1.27f) return null
        val shift=estimate(next,gain)
        if (abs(shift.x)>w*.04f || abs(shift.y)>h*.04f || shift.error>if (short) 22f else 17f) return null
        return shift
    }
    private fun estimate(other: Luma, gain: Float): Shift {
        val refine=min(w,h)>=240
        val initial=if (refine) half.estimate(other.half,gain) else null
        val cx=(initial?.x ?: 0)*2
        val cy=(initial?.y ?: 0)*2
        val radius=if (refine) 2 else min(10,max(2,(min(w,h)*.04f).roundToInt()))
        val margin=max(abs(cx),abs(cy))+radius+1
        if (2*margin>=min(w,h)) return Shift(0,0,gain,100f)
        val stride=max(1,min(w,h)/46)
        var best=Float.MAX_VALUE
        var dx=0
        var dy=0
        for (y in cy-radius..cy+radius) for (x in cx-radius..cx+radius) {
            val delta=y*w+x
            var loss=0f
            var count=0
            for (row in margin until h-margin step stride) {
                val start=row*w
                for (i in start+margin until start+w-margin step stride) {
                    val diff=abs(get(i)-other[i+delta]*gain)
                    loss+=diff.coerceAtMost(32f)
                    count++
                }
            }
            val cost=loss/max(count,1)+.012f*(abs(x)+abs(y))
            if (cost<best) { best=cost; dx=x; dy=y }
        }
        return Shift(dx,dy,gain,best)
    }
}
