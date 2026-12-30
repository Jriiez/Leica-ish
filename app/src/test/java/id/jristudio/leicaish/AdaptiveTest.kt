package id.jristudio.leicaish

import id.jristudio.leicaish.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

class AdaptiveTest {
    @Test fun deviceLabelsAreNotDuplicated() {
        assertEquals("Google Pixel 9",deviceName("GOOGLE","  Pixel   9 "))
        assertEquals("Samsung SM-S921B",deviceName("samsung","SAMSUNG SM-S921B"))
        assertEquals("POCO X6 Pro",deviceName("POCO","POCO X6 Pro"))
        assertEquals("Android",deviceName("unknown","  "))
        assertEquals("ABC-1",deviceName(null,"ABC-1"))
    }
    @Test fun zoomTransitionsDoNotOvershoot() {
        for ((a,b) in listOf(1f to 5f,5f to 2f,3f to 1f)) {
            val values=(0..30).map { Optics.ease(a,b,it/30f) }
            assertEquals(a,values.first(),.00001f)
            assertEquals(b,values.last(),.00001f)
            assertTrue(values.zipWithNext().all { (x,y) -> (b-a)*(y-x)>=0 })
            assertEquals(sqrt(a*b),values[15],.00001f)
            assertTrue(abs(values[1]-a)<abs(values[15]-values[14]))
        }
    }
    @Test fun detectStopsAndPhysicalExceptions() {
        assertEquals(3f,Optics.physicalStop(2.88f),.0001f)
        assertTrue(Optics.isCropTap(1f,2f,listOf(3f)))
        assertFalse(Optics.isCropTap(1f,3f,listOf(3f)))
        assertFalse(Optics.isCropTap(1f,.6f,emptyList()))
        assertEquals(listOf(.5f,1f,2f,3f,5f),Optics.keys(.5f,listOf(3f,5f)))
        assertTrue(2.5f in Optics.keys(.6f,listOf(2.5f)))
    }
    @Test fun logicalRouteCanCrossOneInAClip() {
        val logical=Optics.duringClip(true,.5f,1f,12f)
        for (z in listOf(.5f,.6f,1f,2f,5f,12f)) assertTrue(logical.contains(z))
        assertFalse(logical.contains(.4f))
        assertFalse(Optics.duringClip(true,null,1f,8f).contains(.6f))
    }
    @Test fun standaloneLensUsesItsOwnCropRange() {
        assertEquals(ZoomBounds(.6f,2.4f),Optics.duringClip(false,.5f,.6f,4f))
        assertEquals(ZoomBounds(3f,12f),Optics.duringClip(false,.5f,3f,4f))
    }
    @Test fun stabilizerSelectionFollowsCapabilities() {
        val modes=Stabilizer.entries.toList()
        assertEquals(Stabilizer.EIS,preferredStabilizer(modes,VideoSpec()))
        assertEquals(Stabilizer.OIS,preferredStabilizer(modes,VideoSpec(fps=60)))
        assertEquals(Stabilizer.OFF,preferredStabilizer(listOf(Stabilizer.OFF),VideoSpec()))
        assertEquals(Stabilizer.EIS,preferredStabilizer(listOf(Stabilizer.OFF,Stabilizer.EIS),VideoSpec(Quality.UHD)))
        assertEquals(Stabilizer.OFF,preferredStabilizer(modes,null))
    }
    @Test fun cadenceIgnoresSchedulingJitter() {
        for ((hz,fps) in listOf(60 to 60,30 to 30,30 to 24,60 to 30,60 to 24)) {
            val c=FrameClock(fps)
            val out=(0 until hz*60).mapNotNull {
                val sensor=40_000_000_000L+it*1_000_000_000L/hz
                c.presentation(sensor,sensor+6_000_000L*(it%3))
            }
            assertEquals("$hz to $fps",fps*60,out.size)
            assertTrue(out.zipWithNext().all { (a,b)->abs((b-a)-1e9/fps)<=1.01 })
            assertEquals(0,c.missed)
        }
    }
    @Test fun preserveRealGapsAndSuppressDuplicates() {
        val c=FrameClock(30)
        val a=c.presentation(1_000_000,2_000_000)!!
        assertNull(c.presentation(1_000_000,6_000_000))
        val b=c.presentation(101_000_000,104_000_000)!!
        assertEquals(100_000_000,b-a)
        assertEquals(2L,c.missed)
        val d=c.presentation(100,137_000_000)!!
        assertTrue(d>b)
    }

    private val limits=CaptureLimits(100_000L..100_000_000L,50..6400,90_000_000L)
    private val meter=Exposure(32_000_000L,1600)
    @Test fun nightTradesGainForLongerShutterAndProtectsLights() {
        val p=BurstPlan.plan(true,meter,limits,1f,.01f,false,true)
        assertEquals(5,p.steps.size)
        assertTrue(p.manual)
        val normal=p.steps.first().exposure!!
        assertTrue(normal.nanos>meter.nanos && normal.iso<meter.iso)
        assertEquals(4,p.steps.count { it.exposure==normal })
        assertTrue(p.steps.last().bracket)
        assertEquals(normal.product/4,p.steps.last().exposure!!.product,1.0)
    }
    @Test fun boundedWhenMovingZoomedOrLimited() {
        val shaking=BurstPlan.plan(true,meter,limits,3f,.5f,false,true)
        assertEquals(3,shaking.steps.size)
        for (s in shaking.steps) {
            val e=s.exposure!!
            assertTrue(e.nanos<=5_555_557 && e.nanos in limits.nanos)
            assertTrue(e.iso in limits.iso)
            assertFalse(s.bracket)
        }
        assertEquals(3,BurstPlan.plan(true,meter,limits,1f,.02f,true,true).steps.size)
    }
    @Test fun unsupportedManualStillGetsMultipleExposures() {
        val p=BurstPlan.plan(true,meter,null,1f,.02f,false,true)
        assertEquals(4,p.steps.size)
        assertFalse(p.manual)
        assertTrue(p.steps.all { !it.bracket })
        assertEquals(p,BurstPlan.plan(true,meter,limits,1f,.02f,false,true).automatic())
        assertFalse(BurstPlan.plan(true,Exposure(0,0),limits,1f,.02f,false,true).manual)
    }
    @Test fun ordinaryAndIncompatibleShotsRemainFast() {
        assertEquals(BurstPlan.single,BurstPlan.plan(true,meter,limits,1f,.02f,false,false))
        assertEquals(BurstPlan.single,BurstPlan.plan(false,Exposure(1000000,100),limits,1f,.02f,false,true))
        assertEquals(3,BurstPlan.plan(false,meter,limits,1f,.02f,false,true).steps.size)
    }
    private val w=640
    private val h=480
    private fun chart(dx: Int,dy: Int,scale: Float=1f): Luma {
        val r=Random(3+dx)
        return Luma(w,h,ByteArray(w*h) {
            val x=it%w-dx
            val y=it/w-dy
            val scene=(110+30*sin(x/8.0)+40*cos(y/13.0)+((x/21+y/17)%2)*38)
            (scene*scale+r.nextInt(-3,4)).roundToInt().coerceIn(0,255).toByte()
        })
    }
    @Test fun realignTranslationAndRejectBadMatches() {
        val ref=chart(0,0)
        for ((x,y) in listOf(8 to -5,-10 to 4,0 to 0)) {
            val s=ref.register(chart(x,y),false)!!
            assertEquals(x,s.x)
            assertEquals(y,s.y)
        }
        assertNull(ref.register(Luma(w,h,ByteArray(w*h){ 20 }),false))
    }
    @Test fun alignUnderexposedBracket() {
        val ref=chart(0,0)
        val s=ref.register(chart(6,4,.54f),true)!!
        assertEquals(6,s.x)
        assertEquals(4,s.y)
        assertEquals(1.85f,s.gain,.14f)
        assertNull(ref.register(chart(0,0),true))
    }
}
