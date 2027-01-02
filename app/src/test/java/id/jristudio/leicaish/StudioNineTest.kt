package id.jristudio.leicaish

import id.jristudio.leicaish.model.*
import org.junit.Assert.*
import org.junit.Test

class StudioNineTest {
    private val fhd=Pixels(1920,1080)
    private val padded=Pixels(1920,1088)
    private val uhd=Pixels(3840,2160)
    private val hd=Pixels(1280,720)

    @Test fun metadataDoesNotBlockA60Trial() {
        for (ranges in listOf(emptyList(),listOf(30..30),listOf(15..60),listOf(60..60))) {
            assertEquals(listOf(FastRoute.AE),StreamPolicy.attempts60(ranges,33_333_334L,emptyList(),false,false))
        }
        assertEquals(listOf(FastRoute.AE,FastRoute.BURST,FastRoute.SENSOR),
            StreamPolicy.attempts60(listOf(60..60),16_666_667L,listOf(120..120),true,false))
    }
    @Test fun rejectionCannotRewriteTheDesiredRate() {
        for (spec in Formats.candidates.filter { it.fps==60 }) {
            val rest=Formats.candidates.filterNot { it==spec }
            assertNull(StreamPolicy.choose(rest,spec))
            assertEquals(spec,StreamPolicy.choose(rest+spec,spec))
            assertFalse(StreamPolicy.allowReduction(true,spec,false))
        }
    }
    @Test fun preferAnExactCommonSizeAndRetryAlignedBuffers() {
        val sizes=listOf(uhd,padded,fhd,hd,padded)
        assertEquals(listOf(fhd,padded,uhd), StreamPolicy.fhdInputs(sizes,sizes.reversed()))
        assertEquals(padded, StreamPolicy.fhdInputs(sizes,listOf(padded,uhd)).first())
        assertEquals(fhd, StreamPolicy.fhdInputs(sizes,emptyList()).first())
    }
    @Test fun recorderOnlySizesNeverReachSurfaceTexture() {
        assertEquals(listOf(padded),StreamPolicy.fhdInputs(listOf(padded),listOf(fhd)))
        assertEquals(listOf(Pixels(1920,1072)),StreamPolicy.fhdInputs(listOf(Pixels(1920,1072)),emptyList()))
        assertTrue(StreamPolicy.fhdInputs(listOf(hd),listOf(fhd)).isEmpty())
        assertTrue(StreamPolicy.fhdInputs(listOf(Pixels(1080,1920)),listOf(fhd)).isEmpty())
    }
    @Test fun encoderFboFollowsRotationAndUsesTheSameCenteredCrop() {
        for (size in listOf(fhd,padded,Pixels(1920,1440),Pixels(1920,1072))) {
            for (angle in listOf(0,90,180,270)) {
                val portrait=angle%180!=0
                val aspect=if(portrait) 9f/16 else 16f/9
                val geometry=Geometry(angle,false,size,size,Pixels(4000,3000))
                val plan=geometry.frame(0,aspect)
                val crop=plan.preview.cropped(plan.previewSpan)
                assertEquals(aspect,crop.aspect,.002f)
                assertEquals(fhd.upright(angle),StreamPolicy.gradeSize(crop,VideoSpec(fps=60),portrait))
                assertEquals(crop,StreamPolicy.gradeSize(crop,null,portrait))
                assertEquals(crop,StreamPolicy.gradeSize(crop,VideoSpec(gate=Gate.FULL),portrait))
                assertEquals(crop,StreamPolicy.gradeSize(crop,VideoSpec(Quality.UHD),portrait))
            }
        }
    }
    @Test fun liveIsIndependentOfSuperVideo() {
        val all=Stabilizer.entries.toList()
        assertEquals(Stabilizer.OIS,LiveOptions(stabilization=LiveStab.STANDARD).hardware(all))
        assertEquals(Stabilizer.EIS,LiveOptions(stabilization=LiveStab.SUPER).hardware(all))
        assertEquals(Stabilizer.SUPER,LiveOptions(stabilization=LiveStab.STANDARD)
            .hardware(listOf(Stabilizer.OFF,Stabilizer.SUPER)))
        assertEquals(Stabilizer.OFF,LiveOptions().hardware(listOf(Stabilizer.OFF)))
    }
}
