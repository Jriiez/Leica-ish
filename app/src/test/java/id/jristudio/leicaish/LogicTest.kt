package id.jristudio.leicaish

import id.jristudio.leicaish.model.*
import id.jristudio.leicaish.storage.MotionPhoto
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.abs

class LogicTest {
    private fun near(actual: Float, expected: Float) = assertEquals(expected,actual,.0001f)
    @Test fun fourThreeDoesNotCropDefaultBuffer() {
        assertEquals(Span(1f,1f),cropSpan(naturalAspect(1440,1080,90),Frame.STANDARD.aspect(.45f)))
    }
    @Test fun squareAndWideCropDifferentAxes() {
        val wide = cropSpan(.75f,Frame.WIDE.aspect(.45f))
        near(wide.x,.75f)
        near(wide.y,1f)
        assertEquals(Span(1f,.75f),cropSpan(.75f,1f))
    }
    @Test fun meteringMatchesAllRotations() {
        val span = Span(1f,1f)
        val corners = listOf(Span(0f,0f),Span(0f,1f),Span(1f,1f),Span(1f,0f))
        for (k in 0..3) {
            assertEquals(corners[k],toSensor(0f,0f,span,k*90,false))
            assertEquals(corners[k],toSensor(1f,0f,span,k*90,true))
        }
    }
    @Test fun fullAndMirrorKeepFocusInsideSensor() {
        for (frame in Frame.entries) for (rot in listOf(0,90,180,270)) for (front in listOf(true,false)) {
            val span = cropSpan(naturalAspect(1440,1080,rot),frame.aspect(1220f/2712))
            for (x in listOf(0f,.5f,1f)) for (y in listOf(0f,.5f,1f)) {
                val p = toSensor(x,y,span,rot,front)
                assertTrue(p.x in 0f..1f && p.y in 0f..1f)
                if (x==.5f && y==.5f) assertEquals(Span(.5f,.5f),p)
            }
        }
    }
    @Test fun evIsRoundedToSupportedSteps() {
        assertEquals(3,quantizeEV(.92f,1f/3,-6,6))
        assertEquals(6,quantizeEV(7f,.3333f,-6,6))
        assertEquals(-6,quantizeEV(-9f,1f/3,-6,6))
        assertEquals(0,quantizeEV(4f,0f,0,0))
    }
    @Test fun sensorRotationInvertsForSelfie() {
        assertEquals(0,jpegRotation(90,270,false))
        assertEquals(180,jpegRotation(270,90,true))
        assertEquals(0,jpegRotation(270,270,true))
    }
    @Test fun orientationHasHysteresis() {
        assertEquals(0,snapOrientation(49,0))
        assertEquals(90,snapOrientation(61,0))
        assertEquals(90,snapOrientation(40,90))
        assertEquals(270,snapOrientation(-1,270))
        assertEquals(0,snapOrientation(352,270))
    }
    @Test fun distinguishFocalLengthAndRejectMissingValues() {
        assertTrue(widerThanMain(25f,14f))
        assertFalse(widerThanMain(25f,23f))
        assertFalse(widerThanMain(25f,0f))
        assertFalse(widerThanMain(0f,12f))
    }
    @Test fun guardDegradesWithoutModifyingPreference() {
        val saved = Glass()
        assertEquals(saved,Power(battery=21).effective(saved))
        assertEquals(1,Power(battery=20).stage(saved))
        assertTrue(Power(thermal=2).effective(saved).bend < saved.bend)
        assertEquals(Finish.MATTE,Power(thermal=3).effective(saved).finish)
        assertEquals(Finish.MATTE,Power(battery=5).effective(saved).finish)
        assertEquals(Finish.LIQUID,saved.finish)
        assertEquals(1,Power(saver=true).stage(saved))
    }
    @Test fun criticalHeatOverridesManualGuard() {
        val manual = Glass(guard=false)
        assertEquals(0,Power(thermal=2,battery=10).stage(manual))
        assertEquals(2,Power(thermal=4).stage(manual))
    }
    @Test fun motionContainerFollowsMarkerLengths() {
        val jpeg = byteArrayOf(-1,-40,1,2,3,4,-1,-39)
        val clip = ByteArray(270) { it.toByte() }
        val out = ByteArrayOutputStream()
        MotionPhoto.write(jpeg.inputStream(),clip.inputStream(),clip.size.toLong(),out)
        val data = out.toByteArray()
        assertArrayEquals(byteArrayOf(-1,-40,-1,-31),data.copyOfRange(0,4))
        val jpegStart = 4+(data[4].toInt() and 255)*256+(data[5].toInt() and 255)
        val xml = data.copyOfRange(6,jpegStart).decodeToString()
        assertTrue(xml.contains("Item:Length=\"270\""))
        assertTrue(xml.contains("Camera:MotionPhoto=\"1\""))
        assertArrayEquals(jpeg.drop(2).toByteArray(),data.copyOfRange(jpegStart,data.size-clip.size))
        assertArrayEquals(clip,data.takeLast(270).toByteArray())
    }
    @Test(expected=IllegalArgumentException::class)
    fun corruptMotionBaseIsRejected() {
        MotionPhoto.write(byteArrayOf(5,1).inputStream(),byteArrayOf(1).inputStream(),1,ByteArrayOutputStream())
    }
}
