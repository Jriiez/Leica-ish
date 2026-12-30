package id.jristudio.leicaish

import id.jristudio.leicaish.model.*
import id.jristudio.leicaish.storage.StillData
import java.nio.ByteBuffer
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class RevisionTest {
    private val main = Geometry(90,false,Pixels(1920,1440),Pixels(4000,3000),Pixels(4000,3000))
    private val center = Span(.5f,.5f)
    private fun at(m: FloatArray,p: Span) =
        Span(m[0]*p.x+m[4]*p.y+m[12],m[1]*p.x+m[5]*p.y+m[13])
    private fun nearly(s: Span, t: Span) {
        assertEquals(s.x,t.x,.00002f)
        assertEquals(s.y,t.y,.00002f)
    }
    @Test fun landscapeSensorsBecomePortraitExactlyOnce() {
        val f = main.frame(0,.75f)
        assertEquals(Pixels(1440,1920),f.preview.cropped(f.previewSpan))
        assertEquals(Pixels(3000,4000),f.jpeg.cropped(f.jpegSpan))
        nearly(Span(0f,1f),at(f.matrix(f.previewSpan),Span(0f,0f)))
        nearly(Span(0f,0f),at(f.matrix(f.jpegSpan),Span(1f,0f)))
    }
    @Test fun displayCompensationFrontAndRear() {
        assertEquals(listOf(90,0,270,180),listOf(0,90,180,270).map { relativeRotation(90,it,false) })
        assertEquals(listOf(270,0,90,180),listOf(0,90,180,270).map { relativeRotation(270,it,true) })
        assertEquals(0,remainingRotation(270,90))
        assertEquals(90,remainingRotation(90,0))
    }
    @Test fun previewExifCompositionAccountsForSelfieMirror() {
        for (front in listOf(false,true)) for (screen in 0..270 step 90) for (device in 0..270 step 90) {
            val sensor = if (front) 270 else 90
            val sign = if (front) -1 else 1
            val rendered = relativeRotation(sensor,screen,front)
            val final = (rendered + sign*remainingRotation(device,screen)+360)%360
            assertEquals(jpegRotation(sensor,device,front),final)
        }
    }
    @Test fun differentStreamAspectUsesTheSameSensorRectangle() {
        val g = main.copy(preview=Pixels(1920,1080))
        val f = g.frame(0,.75f)
        nearly(Span(1f,.75f),f.previewSpan)
        nearly(Span(.75f,.75f),f.jpegSpan)
        nearly(Span(.75f,.75f),f.sensorSpan)
        assertEquals(Pixels(1080,1440),f.preview.cropped(f.previewSpan))
        assertEquals(Pixels(2250,3000),f.jpeg.cropped(f.jpegSpan))
    }
    @Test fun noStretchAndIdenticalMeteringAcrossAllCombinations() {
        for (sensor in 0..270 step 90) for (display in 0..270 step 90)
            for (front in listOf(false,true)) for (ratio in listOf(.75f,.5625f,1220f/2712f,1f)) {
                val g = main.copy(sensor=sensor,front=front,preview=Pixels(1920,1080))
                val f = g.frame(display,ratio)
                val m = f.matrix(f.previewSpan)
                val j = f.matrix(f.jpegSpan)
                nearly(center,at(m,center))
                assertEquals(ratio,f.preview.aspect*f.previewSpan.x/f.previewSpan.y,.00001f)
                assertEquals(ratio,f.jpeg.aspect*f.jpegSpan.x/f.jpegSpan.y,.00001f)
                fun map(p: Span, a: Pixels): Span {
                    val span = cropSpan(g.active.aspect,a.aspect)
                    return Span(.5f+(p.x-.5f)*span.x,.5f+(p.y-.5f)*span.y)
                }
                for (x in listOf(0f,.37f,1f)) for (y in listOf(0f,.6f,1f)) {
                    val pt = Span(x,y)
                    nearly(f.focus(x,y),map(at(m,pt),g.preview))
                    nearly(f.focus(x,y),map(at(j,pt),g.jpeg))
                }
            }
    }
    @Test fun producerQuarterTurnsAndFlipsKeepCropAndTranslation() {
        // Delapan basis BufferQueue dengan crop asimetris.
        for (swapped in listOf(false,true)) for (sx in listOf(-1f,1f)) for (sy in listOf(-1f,1f)) {
            val st = FloatArray(16)
            st[if (swapped) 4 else 0] = .93f*sx
            st[if (swapped) 1 else 5] = .87f*sy
            st[12] = .02f+if(sx<0f) .93f else 0f
            st[13] = .09f+if(sy<0f) .87f else 0f
            val inv = FloatArray(16)
            QueueAxes.unrotate(st,inv)
            for (x in listOf(0f,.63f,1f)) for (y in listOf(0f,.21f,1f)) {
                val p = Span(x,y)
                nearly(Span(.02f+x*.93f,.09f+y*.87f),at(st,at(inv,p)))
            }
        }
    }
    @Test fun sameOrientationRegardlessOfProducerRotation() {
        val f = main.frame(0,.75f)
        val m = f.matrix(f.previewSpan)
        val st = floatArrayOf(0f,-1f,0f,0f, -1f,0f,0f,0f, 0f,0f,1f,0f, 1f,1f,0f,1f)
        val inv = FloatArray(16)
        QueueAxes.unrotate(st,inv)
        val p = Span(.37f,.16f)
        nearly(at(st,at(inv,at(m,p))),f.focus(p.x,p.y))
    }
    private val primary = Optic("0",5.6f,25f)
    private val candidates = listOf(
        Candidate(RouteType.PROBE, Optic("21",1.2f,11f)),
        Candidate(RouteType.DIRECT,Optic("3",1.8f,14f)),
        Candidate(RouteType.PHYSICAL,Optic("0 → 4",2.1f,16f)),
        Candidate(RouteType.PHYSICAL,Optic("0 → 2",1.7f,13f)),
        Candidate(RouteType.DIRECT,Optic("5",1.6f,46f)))
    @Test fun zoomRatioOutPrecedesPhysicalThenDirect() {
        val order = UltraPolicy.rank(primary,.75f,candidates)
        assertEquals(listOf("0","0 → 2","0 → 4","3","21"),order.map { it.optic.id })
        assertEquals(.75f,UltraPolicy.ratioTarget(.60f,.75f),0f)
        assertEquals(.60f,UltraPolicy.ratioTarget(.60f,.50f),0f)
    }
    @Test fun noLogicalZoomAndNoOemAccess() {
        assertEquals(RouteType.PHYSICAL,UltraPolicy.rank(primary,1f,candidates).first().type)
        assertTrue(UltraPolicy.rank(primary,null,emptyList()).isEmpty())
        assertFalse(UltraPolicy.matches(.60f,1f))
        assertFalse(UltraPolicy.matches(.60f,null))
        assertTrue(UltraPolicy.matches(.60f,.616f))
        assertEquals(listOf("2","3","4","21"),UltraPolicy.probes)
    }
    @Test fun shorterFocalWhenSensorDataMissingButNoMacroFalsePositive() {
        val direct = Candidate(RouteType.DIRECT,Optic("7",2f,0f))
        assertEquals(listOf(direct),UltraPolicy.rank(primary,null,listOf(direct,candidates.last())))
    }
    @Test fun yuvHandlesRowPaddingAndInterleavedUvs() {
        val dst = ByteArray(12)
        val luma = ByteBuffer.wrap(byteArrayOf(99,1,2,3,4,0,0,5,6,7,8)).apply { position(1) }
        StillData.copyPlane(luma,6,1,4,2,dst,0,1)
        StillData.copyPlane(ByteBuffer.wrap(byteArrayOf(9,0,11)),4,2,2,1,dst,8,2)
        StillData.copyPlane(ByteBuffer.wrap(byteArrayOf(10,0,12)),4,2,2,1,dst,9,2)
        assertArrayEquals(ByteArray(12) { (it+1).toByte() },dst)
    }
    @Test fun shimmerIsSmoothedBoundedAndIndependentOfFps() {
        fun sample(step: Long): Shine {
            val filter = ShineFilter()
            filter.next(0f,9.81f,0f,1_000_000_000,0)
            var current = Shine()
            for (t in step..100_000_000L step step) current = filter.next(20f,0f,-19f,1_000_000_000+t,0)
            return current
        }
        val a = sample(10_000_000L)
        val b = sample(20_000_000L)
        assertTrue(a.x in .40f.. .55f && a.y in -.55f.. -.40f)
        assertTrue(abs(b.x-a.x)<.0001f)
    }
}
