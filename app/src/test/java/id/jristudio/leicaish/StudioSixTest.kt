package id.jristudio.leicaish

import id.jristudio.leicaish.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class StudioSixTest {
    private val fhd=VideoSpec()
    private val uhd60=VideoSpec(Quality.UHD,60)
    @Test fun cacheExpiry() {
        assertTrue(ProbePolicy.fresh(1500,false))
        assertFalse(ProbePolicy.fresh(3_600_000,false))
        assertTrue(ProbePolicy.fresh(86_400_000,true))
        assertFalse(ProbePolicy.fresh(-1,true))
        assertFalse(ProbePolicy.fresh(604_800_000,true))
    }
    @Test fun evaluateFastRoutes() {
        val standard=listOf(15..30,30..30)
        val fast=standard+listOf(30..60)
        assertEquals(listOf(FastRoute.AE),StreamPolicy.candidates(fast,0,emptyList(),true))
        assertTrue(StreamPolicy.candidates(standard,33_333_333,emptyList(),true).isEmpty())
        assertTrue(StreamPolicy.candidates(fast,33_333_333,listOf(30..120),true).isEmpty())
        assertEquals(listOf(FastRoute.BURST),StreamPolicy.candidates(standard,33_333_333,listOf(120..120),false))
        assertEquals(listOf(FastRoute.SENSOR),StreamPolicy.candidates(standard,16_666_667,emptyList(),true))
        assertEquals(FastRoute.entries,StreamPolicy.candidates(fast,16_666_667,listOf(60..60),true))
    }
    @Test fun restoreMain() {
        val aux=listOf(VideoSpec(Quality.UHD),fhd)
        for (goal in listOf(uhd60,fhd.copy(fps=60))) {
            assertEquals(fhd,StreamPolicy.choose(aux,goal,true))
            assertEquals(goal,StreamPolicy.choose(aux+goal,goal,false))
        }
        assertEquals(VideoSpec(Quality.HD),StreamPolicy.choose(listOf(VideoSpec(Quality.HD)),uhd60,true))
        assertNull(StreamPolicy.choose(emptyList(),uhd60,false))
    }
    @Test fun guardSwitch() {
        assertTrue(StreamPolicy.bridge(fhd,listOf(fhd,uhd60),listOf(fhd),false))
        assertFalse(StreamPolicy.bridge(fhd,listOf(fhd),emptyList(),false))
        assertFalse(StreamPolicy.bridge(fhd,listOf(fhd),listOf(fhd),true))
        assertFalse(StreamPolicy.bridge(uhd60,listOf(uhd60),listOf(uhd60),false))
    }
    @Test fun clockRebaseAcrossCameraIds() {
        val c=FrameClock(30)
        var last=0L
        for (base in listOf(20_000_000_000L,45_000_000_000L,2_000_000L)) {
            c.rebase()
            for (i in 0..20) {
                val now=if(last==0L) 300_000_000L else last+33_333_333
                val p=checkNotNull(c.presentation(base+33_333_333L*i,now))
                assertTrue(p>last && abs(now-p)<5L)
                last=p
            }
        }
        assertEquals(0L,c.missed)
    }
    @Test fun realCadenceAndWarmup() {
        for (fps in listOf(30,60,120)) {
            val probe=SensorCadence()
            for (i in 1..25) {
                assertNull(probe.add(i*1_000_000_000L/fps))
                assertNull(probe.add(i*1_000_000_000L/fps))
            }
            assertEquals(fps.toFloat(),checkNotNull(probe.add(26_000_000_000L/fps)),.001f)
        }
    }
    @Test fun exposureBounds() {
        assertEquals(16_000_000L to 200,StreamPolicy.exposure(3.2e9,10000,100_000_000,100,400))
        assertEquals(16_000_000L to 400,StreamPolicy.exposure(9.0e10,10000,100_000_000,100,400))
        assertEquals(10000L to 100,StreamPolicy.exposure(1.0,10000,100_000_000,100,400))
    }
    @Test fun zoomVelocity() {
        for ((a,b) in listOf(1f to 5f,5f to 1f,1f to 2f)) {
            val duration=ZoomMotion.durationMs(a,b)
            assertTrue(duration in 250f..350f)
            val steps=(duration*.06f).roundToInt()
            val deltas=(0..steps).map { ln(ZoomMotion.tap(a,b,it.toFloat()/steps)) }.zipWithNext { x,y -> abs(y-x) }
            assertTrue(deltas.max()<.11f && deltas.first()<.01f && deltas.last()<.01f)
        }
    }
}
