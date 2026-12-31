package id.jristudio.leicaish

import id.jristudio.leicaish.model.*
import id.jristudio.leicaish.storage.MotionPhoto
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class StudioEightTest {
    @Test fun needFixedOrIndependentRoute() {
        val variable=listOf(30..60)
        assertEquals(emptyList<FastRoute>(),StreamPolicy.lockedRoutes(variable,16_666_666L,emptyList(),false,true))
        assertEquals(listOf(FastRoute.SENSOR),StreamPolicy.lockedRoutes(variable,16_666_666L,emptyList(),true,true))
        assertEquals(listOf(FastRoute.AE),StreamPolicy.lockedRoutes(variable+listOf(60..60),16_666_666L,emptyList(),false,false))
        assertEquals("1080p",Quality.FHD.label)
    }
    @Test fun keepChoiceOnMain() {
        val wish=VideoSpec(Quality.UHD,60)
        assertNull(StreamPolicy.choose(listOf(VideoSpec()),wish,false))
        assertEquals(VideoSpec(),StreamPolicy.choose(listOf(VideoSpec()),wish,true))
        assertEquals(wish,StreamPolicy.choose(listOf(VideoSpec(),wish),wish,false))
    }
    @Test fun dimBoostRejectsTransients() {
        val b=DimBoost()
        assertFalse(b.update(0,true,800,15_000_000))
        assertFalse(b.update(350,true,800,15_000_000))
        assertTrue(b.update(400,true,800,15_000_000))
        assertEquals(.36f,b.ev,0f)
        assertFalse(b.update(500,true,320,12_000_000))
        assertFalse(b.update(510,true,100,10_000_000))
        assertTrue(b.update(1200,true,100,10_000_000))
        assertEquals(0f,b.ev,0f)
        assertFalse(b.update(2000,false,1000,10_000_000))
    }
    @Test fun noPhantomControls() {
        assertTrue(Features().stops(1f,5f).all {it in 1f..5f})
        assertEquals(listOf(1f),Features().stops(1f,1f))
        val opt=LiveOptions(stabilization=LiveStab.SUPER)
        assertEquals(Stabilizer.OFF,opt.hardware(listOf(Stabilizer.OFF)))
        assertEquals(listOf(LiveStab.OFF,LiveStab.STANDARD),opt.modes(listOf(Stabilizer.OFF,Stabilizer.OIS)))
        assertEquals(Stabilizer.OIS,opt.hardware(listOf(Stabilizer.OFF,Stabilizer.OIS)))
        assertEquals(Stabilizer.EIS,opt.hardware(Stabilizer.entries))
    }
    @Test fun allDurationsPreserveRealShutter() {
        for(n in 15..30) {
            val b=LiveBuffer()
            val opt=LiveOptions(n)
            var cut:LiveCut?=null
            for(i in 0..69) {
                if(i==30) b.trigger(3_000_000L,opt)
                b.push(Sample(i*100_000L,byteArrayOf(1),true))?.let {cut=it}
            }
            val result=checkNotNull(cut)
            assertEquals(opt.beforeUs,result.shutterUs)
            assertEquals(n,result.samples.size)
            assertEquals(opt.durationUs,result.durationUs)
            assertFalse(b.capturing)
        }
    }
    @Test fun coldStartUsesPostRollAndWaitsForSync() {
        val b=LiveBuffer()
        b.trigger(0L,LiveOptions(15))
        assertNull(b.push(Sample(0L,byteArrayOf(0),false)))
        for(i in 1..15) assertNull(b.push(Sample(i*100_000L,byteArrayOf(1),true)))
        val result=checkNotNull(b.push(Sample(1_600_000L,byteArrayOf(1),true)))
        assertEquals(0L,result.shutterUs)
        assertTrue(result.samples.first().sync)
        assertEquals(15,result.samples.size)
    }
    @Test fun xmpUsesMeasuredShutter() {
        val dest=ByteArrayOutputStream()
        MotionPhoto.write(byteArrayOf(-1,-40,-1,-39).inputStream(),byteArrayOf(1,2).inputStream(),2,dest,1_432_000)
        assertTrue(dest.toString("ISO-8859-1").contains("MotionPhotoPresentationTimestampUs=\"1432000\""))
        assertArrayEquals(byteArrayOf(1,2),dest.toByteArray().takeLast(2).toByteArray())
    }
    @Test fun catalogIsComplete() {
        assertEquals(14,Template.entries.map {it.title}.distinct().size)
        assertEquals(listOf(3,2,3,5,1),MarkGroup.entries.map {group->Template.entries.count{it.group==group}})
    }
}
