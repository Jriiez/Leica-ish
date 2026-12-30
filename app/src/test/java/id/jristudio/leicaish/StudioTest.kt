package id.jristudio.leicaish

import id.jristudio.leicaish.model.*
import id.jristudio.leicaish.ui.Quick
import org.junit.Assert.*
import org.junit.Test
import java.io.StringReader
import java.nio.ByteBuffer

class StudioTest {
    private val identity = """
        TITLE "Test LUT"
        DOMAIN_MIN 0 0 0
        DOMAIN_MAX 1 1 1
        LUT_3D_SIZE 2
        0 0 0
        1 0 0 # red
        0 1 0
        1 1 0
        0 0 1
        1 0 1
        0 1 1
        1 1 1
    """.trimIndent()
    @Test fun cubeImport() {
        val data = Cube.parse(StringReader(identity))
        assertEquals(2,data.size)
        assertEquals("Test LUT",data.title)
        assertEquals(24,data.rgb.size)
        assertEquals(255,data.rgb[3].toInt() and 255)
        assertEquals(0,data.rgb[5].toInt())
        assertEquals(255,data.rgb[14].toInt() and 255)
    }
    @Test fun cubeRejectsMalformedRowsAndDimensions() {
        listOf(identity.replace("SIZE 2","SIZE 66"),identity.replace("SIZE 2","SIZE -2"),
            identity.dropLast(6),identity+"\n1 0 0",identity.replace("1 1 1","1 1 NaN"),
            identity.replace("MAX 1 1 1","MAX 1 0 1"),"LUT_1D_SIZE 2").forEach { bad ->
            assertTrue(runCatching { Cube.parse(StringReader(bad)) }.isFailure)
        }
    }
    @Test fun videoFitsFrame() {
        for(spec in Formats.candidates) {
            assertEquals(if(spec.gate==Gate.WIDE) .5625f else .75f,spec.aspect,.00001f)
            assertTrue(Formats.compatible(spec,Pixels(spec.width,spec.height),16_666_667,listOf(24..30,30..60)))
        }
        assertEquals(3840,VideoSpec(Quality.UHD).width)
        assertEquals(1440,VideoSpec(gate=Gate.FULL).width)
    }
    @Test fun noFake4kOrSixty() {
        val spec=VideoSpec(Quality.UHD,60)
        val size=Pixels(3840,2160)
        val fps=listOf(30..60)
        assertFalse(Formats.compatible(spec,Pixels(1920,1080),16_666_667L,fps))
        assertFalse(Formats.compatible(spec,size,0,fps))
        assertFalse(Formats.compatible(spec,size,33_333_333L,fps))
        assertFalse(Formats.compatible(spec,size,16_666_667L,listOf(15..30)))
    }
    @Test fun openGateCannotStretchWideSensor() {
        assertFalse(Formats.compatible(VideoSpec(gate=Gate.FULL),Pixels(3840,2160),16_666_667,listOf(30..30)))
    }
    @Test fun fallbackIsSupportedAndPredictable() {
        val pick=VideoSpec(Quality.UHD,60,Gate.FULL)
        val options=listOf(VideoSpec(),VideoSpec(Quality.HD,30,Gate.FULL),VideoSpec(Quality.UHD,30))
        assertEquals(options[1],Formats.nearest(options,pick))
        assertEquals(VideoSpec(),Formats.fallback(options))
        assertNull(Formats.fallback(listOf(pick)))
        assertNull(Formats.nearest(emptyList(),pick))
    }
    @Test fun rateConverterDoesNotHalve24() {
        for((fps,hz) in listOf(24 to 30,30 to 30,60 to 60,30 to 60,24 to 60)) {
            val p=Pacer(fps)
            val frames=(0 until hz*5).count { p.accept(20_000_000L + it*1_000_000_000L/hz) }
            assertEquals(fps*5,frames)
        }
    }
    @Test fun zoomDragHasCorrectDirection() {
        val span=Dial.position(2f)*100f
        assertEquals(2f,Dial.fromDrag(1f,-span,100f,.6f,8f),.0001f)
        assertEquals(.6f,Dial.fromDrag(1f,500f,100f,.6f,8f),.0001f)
        assertEquals(8f,Dial.fromDrag(1f,-500f,100f,.6f,8f),.0001f)
        assertEquals(1f,Dial.snap(.994f),.0001f)
    }
    @Test fun focalLabels() {
        assertEquals(listOf(16,26,52),listOf(.6f,1f,2f).map(Features()::equivalent))
        val real=Features(wideMm=24f,ultraMm=14f)
        assertEquals(14,real.equivalent(.6f))
        assertEquals(48,real.equivalent(2f))
        assertEquals(120,real.equivalent(5f))
    }
    @Test fun quickActionsAndCarousel() {
        assertEquals(17,Quick.entries.size)
        val all=Quick.sorted("GLASS,STYLE,NOPE,GLASS")
        assertEquals(Quick.GLASS,all.first())
        assertEquals(Quick.entries.toSet(),all.toSet())
        assertEquals(listOf("SLO-MO","SINEMATIK","VIDEO","FOTO","POTRET","XPAN","MALAM"),Mode.entries.map {it.label})
        assertEquals(3,Mode.entries.count {it.video})
    }
    @Test fun exposureAndSubjectMap() {
        val image=ByteBuffer.allocate(54*96*4)
        val plain=Meter.analyse(image,96,54)
        assertNull(plain.spot)
        assertEquals(54*96,plain.bins[0])
        for (y in 38..50) for(x in 66..90 step 3) image.putInt((y*96+x)*4,-1)
        val map=Meter.analyse(image,96,54)
        assertEquals(96*54,map.bins.sum())
        assertTrue(map.spot!!.x>.66f && map.spot.y<.33f)
    }
}
