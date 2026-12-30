package id.jristudio.leicaish

import id.jristudio.leicaish.model.*
import id.jristudio.leicaish.storage.Chapters
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.*

class StudioFiveTest {
    @Test fun smoothZoomIsMonotoneAndReversible() {
        for (fps in listOf(60,90,120)) {
            val frames=(ZoomMotion.durationMs(1f,5f)*fps/1000).roundToInt()
            var prev=1f
            repeat(frames+1) {
                val t=it.toFloat()/frames
                val z=ZoomMotion.tap(1f,5f,t)
                assertTrue(z>=prev && z/prev<1.13f)
                assertEquals(z,ZoomMotion.tap(5f,1f,1-t),.00002f)
                prev=z
            }
            assertEquals(5f,prev,0f)
        }
        assertEquals(sqrt(5f),ZoomMotion.tap(1f,5f,.5f),.0001f)
        assertEquals(1f,ZoomMotion.tap(1f,5f,-.5f),0f)
    }
    @Test fun dialRetargetsWithoutOvershoot() {
        for(hz in listOf(60,120)) {
            var v=1f
            repeat(hz/10) {
                v=ZoomMotion.follow(v,5f,1f/hz)
                assertTrue(v in 1f..5f)
            }
            val first=v
            repeat(hz) {
                val next=ZoomMotion.follow(v,.6f,1f/hz)
                assertTrue(next in .6f..v)
                v=next
            }
            assertTrue(first>3.9f)
            assertEquals(.6f,v,0f)
        }
    }
    @Test fun frameGovernorUsesHysteresis() {
        val g=RateGovernor()
        fun rate(ms:Long,iso:Int,hot:Boolean=false)=g.reduce(ms,iso,10_000_000,hot)
        assertFalse(rate(0,1100))
        assertFalse(rate(500,50))
        assertFalse(rate(750,1300))
        assertTrue(rate(2000,1300))
        assertTrue(rate(2400,580))
        assertTrue(rate(3500,80))
        assertFalse(rate(7400,80))
        assertTrue(rate(7500,80,true))
        g.reset()
        assertFalse(rate(7700,80))
    }
    @Test fun defaultFramingRespectsLensAndZoomLimit() {
        assertEquals(1f,StudioOptions(mm=24).entryZoom(26f,10f),0f)
        assertEquals(35f/24f,StudioOptions(mm=35).entryZoom(24f,8f),0f)
        assertEquals(1.4f,StudioOptions(mm=50).entryZoom(24f,1.4f),0f)
        assertFalse(StudioOptions().location)
        assertEquals(-.5f,Style.RICH.tone,0f)
        assertTrue(StudioOptions().quality>StudioOptions(high=false).quality)
    }
    private fun box(name:String,payload:ByteArray)=ByteBuffer.allocate(8+payload.size)
        .putInt(8+payload.size).put(name.toByteArray()).put(payload).array()
    @Test fun chaptersPreserveExistingMetadataAndDataOffsets() {
        val f=File.createTempFile("chapters",".mp4")
        try {
            val before=box("ftyp",ByteArray(4))+box("moov",box("udta",box("meta",byteArrayOf(1,2,3))))
            val media=box("mdat",ByteArray(94){it.toByte()})
            f.writeBytes(before+media)
            assertTrue(Chapters.add(f,listOf(901,352,901)))
            val out=f.readBytes()
            assertArrayEquals(media,out.copyOfRange(before.size,before.size+media.size))
            val text=out.toString(Charsets.ISO_8859_1)
            assertTrue(text.endsWith("Tanda 2"))
            assertTrue(text.lastIndexOf("meta")>text.lastIndexOf("moov"))
            assertTrue(text.indexOf("chpl")>text.lastIndexOf("meta"))
            assertEquals(3520000L,ByteBuffer.wrap(out).getLong(text.indexOf("chpl")+27))
        } finally { f.delete() }
    }
    @Test fun unsupportedFileIsNotModified() {
        val f=File.createTempFile("partial",".mp4")
        try {
            val before=box("moof",byteArrayOf(1))
            f.writeBytes(before)
            assertFalse(Chapters.add(f,listOf(250L)))
            assertArrayEquals(before,f.readBytes())
        } finally {f.delete()}
    }
}
