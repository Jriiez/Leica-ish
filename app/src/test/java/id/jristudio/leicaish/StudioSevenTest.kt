package id.jristudio.leicaish

import id.jristudio.leicaish.model.*
import org.junit.Assert.*
import org.junit.Test

class StudioSevenTest {
    @Test fun explicitSixtyNeverReduces() {
        for(quality in Quality.entries) for(auto in listOf(true,false)) {
            assertFalse(StreamPolicy.allowReduction(auto,VideoSpec(quality,60),false))
        }
        assertTrue(StreamPolicy.allowReduction(true,VideoSpec(),false))
        assertFalse(StreamPolicy.allowReduction(false,VideoSpec(),false))
        assertFalse(StreamPolicy.allowReduction(true,VideoSpec(),true))
    }
    @Test fun rangesDoNotDependOnManufacturer() {
        val ranges=listOf(15..30,30..60,60..60,24..60)
        assertEquals(60..60,StreamPolicy.ae60(ranges))
        assertEquals(30..60,StreamPolicy.ae60(ranges.filterNot { it.first==60 }))
        assertNull(StreamPolicy.ae60(listOf(15..30,30..30)))
        assertEquals(16_666_667L,StreamPolicy.minimumNs(33_333_333,16_666_667))
        assertEquals(16_666_667L,StreamPolicy.minimumNs(16_666_667,0))
    }
    @Test fun cameraEvidenceRequired() {
        val fixed=listOf(60..60)
        assertEquals(listOf(FastRoute.AE),StreamPolicy.candidates(fixed,33_333_333,emptyList(),false,true))
        assertTrue(StreamPolicy.candidates(emptyList(),33_333_333,emptyList(),false,true).isEmpty())
        assertTrue(StreamPolicy.candidates(fixed,33_333_333,emptyList(),false).isEmpty())
        assertEquals(listOf(FastRoute.BURST),StreamPolicy.candidates(emptyList(),33_333_333,listOf(120..120),false))
    }
    @Test fun warmUpDoesNotVeto() {
        val monitor=RateMonitor()
        for (i in 0..16) assertFalse(monitor.sample(i*100L,30f))
        assertFalse(monitor.sample(2300,31f))
        assertFalse(monitor.sample(2900,42f))
        assertFalse(monitor.sample(3400,60f))
        assertFalse(monitor.sample(4100,32f))
        assertFalse(monitor.sample(4700,32f))
        assertTrue(monitor.sample(5300,32f))
        assertFalse(monitor.sample(5900,32f))
        monitor.reset()
        assertFalse(monitor.sample(2000,32f))
    }
    @Test fun bridgeBothDirections() {
        val hd=VideoSpec()
        val aux=VideoSpec(Quality.HD)
        val main=listOf(hd,VideoSpec(Quality.UHD,60))
        assertTrue(StreamPolicy.bridge(hd,main,listOf(aux),false))
        assertEquals(hd,StreamPolicy.bridgeSource(listOf(aux,hd)))
        assertEquals(aux,StreamPolicy.bridgeSource(listOf(aux)))
        assertFalse(StreamPolicy.bridge(hd,main,listOf(aux.copy(fps=24)),false))
        assertFalse(StreamPolicy.bridge(hd,main,listOf(aux),true))
        assertFalse(StreamPolicy.bridge(hd.copy(gate=Gate.FULL),main,listOf(aux),false))
    }
    @Test fun latestInputWins() {
        val box=ZoomMailbox()
        assertTrue(box.offer(.6f))
        for(i in 1..500) assertFalse(box.offer(i/100f))
        assertEquals(5f,box.take())
        assertNull(box.take())
        assertTrue(box.offer(1f))
        assertEquals(1f,box.take())
    }
    @Test fun zoomPacingKeepsFractionalDisplayTicks() {
        for (display in listOf(60,90,120)) for (target in listOf(24,30,60)) {
            val gate=ZoomCadence()
            val count=(0 until display*5).count { gate.accept(it*1_000_000_000L/display,target,false) }
            assertEquals("$display Hz, $target fps",5*target,count)
            assertTrue(gate.accept(8_000_000_000L,target,false))
            assertFalse(gate.accept(8_000_050_000L,target,false))
            assertTrue(gate.accept(8_000_100_000L,target,true))
            gate.reset()
            assertTrue(gate.accept(8_000_150_000L,target,false))
        }
    }
    @Test fun hapticRateLimit() {
        val gate=TickGate()
        assertTrue(gate.accept(0,false))
        assertFalse(gate.accept(18,true))
        assertFalse(gate.accept(40,false))
        assertTrue(gate.accept(40,true))
        assertFalse(gate.accept(55,true))
        assertTrue(gate.accept(100,false))
    }
    @Test fun quickProfilesPreserveState() {
        val grade=Grade(tone=.33f,warmth=-.5f)
        val next=grade.copy(look=grade.look.nextQuick())
        assertEquals(Look.VIVID,next.look)
        assertEquals("STYLE ORIG",next.look.nextQuick().badge)
        assertEquals(grade,next.copy(look=next.look.nextQuick().nextQuick()))
        assertEquals(2,Look.MONO.ordinal)
    }
}
