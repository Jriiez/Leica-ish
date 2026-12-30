package id.jristudio.leicaish.model

import kotlin.math.*

enum class Shutter(val title: String, val delaySeconds: Int = 0) {
    BUTTON("Tombol rana"), TOUCH("Sentuh layar"), TWO("Timer 2 dtk",2), FIVE("Timer 5 dtk",5), TEN("Timer 10 dtk",10)
}
enum class Volume(val title: String) { CAPTURE("Rana"), ZOOM("Zoom"), SYSTEM("Volume sistem") }
enum class Band(val title:String, val code:Int) { AUTO("Auto",3), HZ50("50 Hz",1), HZ60("60 Hz",2) }
enum class Style(val title:String, val tone:Float, val heat:Float) {
    STANDARD("STANDAR",0f,0f), RICH("KONTRAS KAYA",-.50f,0f), BRIGHT("CERAH",.35f,.06f),
    GOLDEN("HANGAT",.06f,.46f), COOL("SEJUK",.04f,-.46f)
}
data class StudioOptions(
    val heif:Boolean=false, val high:Boolean=true, val mm:Int=0, val trackingPhoto:Boolean=false,
    val trackingVideo:Boolean=false, val shutter:Shutter=Shutter.BUTTON,
    val hevc:Boolean=false, val hdrPlus:Boolean=false, val autoRate:Boolean=true, val tags:Boolean=true,
    val center:Boolean=false, val dim:Boolean=false, val mirror:Boolean=true, val volume:Volume=Volume.CAPTURE,
    val rememberMode:Boolean=false, val lastMode:Mode=Mode.PHOTO, val sound:Boolean=false, val film:Boolean=true,
    val band:Band=Band.AUTO, val location:Boolean=false
) {
    fun tracking(video:Boolean)=if(video) trackingVideo else trackingPhoto
    fun entryZoom(wide:Float, max:Float) = if (wide<=0f || mm==0) 1f else (mm/wide).coerceIn(1f,max.coerceAtLeast(1f))
    val quality get()=if(high) 97 else 88
}

/** Hysteresis prevents AE from oscillating when a longer exposure lowers the sensor gain. */
class RateGovernor {
    private var since=-1L
    private var low=false
    fun reset(){since=-1;low=false}
    fun reduce(now:Long,iso:Int,nanos:Long,hot:Boolean):Boolean {
        val energy=iso.toDouble()*nanos/1e6
        val demand=hot || if(low) energy>4200 else energy>9500
        if(demand==low) since=-1L
        else {
            if(since<0) since=now
            if(hot || now-since >= if(low) 3800L else 1200L) {low=demand;since=-1L}
        }
        return low
    }
}

object ZoomMotion {
    fun durationMs(a:Float,b:Float)=(250f+62f*abs(ln(b/a))).coerceIn(250f,350f)
    fun follow(a:Float,b:Float,seconds:Float):Float {
        val distance=ln(b/a)
        if (abs(distance)<.0015f) return b
        val step=distance*(1f-exp(-seconds.coerceIn(.002f,.04f)/.043f))
        return a*exp(step)
    }
    fun tap(a:Float,b:Float,t:Float): Float {
        val u=t.coerceIn(0f,1f)
        if (u<=0f) return a
        if (u>=1f) return b
        // Integrate a trapezoidal velocity with rounded ramps in log space.
        // Constant middle speed avoids a velocity spike halfway to a distant stop.
        val ramp=.22f
        val x=min(u,1f-u)
        val d=if (x>=ramp) x-ramp*.5f else {
            val r=x/ramp
            ramp*r*r*r*(1f-r*.5f)
        }
        val eased=d/(1f-ramp)
        return exp(ln(a)+ln(b/a)*(if (u<=.5f) eased else 1f-eased))
    }
}

