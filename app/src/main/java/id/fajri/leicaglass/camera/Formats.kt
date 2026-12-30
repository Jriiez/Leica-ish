package id.fajri.leicaglass.camera

import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics as C
import android.hardware.camera2.CaptureRequest as Q
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import id.fajri.leicaglass.model.*

/** Session Camera2 -> OES -> GL -> AVC surface. Test the encoder in its native landscape orientation. */
private object Encoders {
    val supported by lazy {
        val codecs = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.toList() }.getOrDefault(emptyList())
        val caps = codecs.filter { it.isEncoder && !it.isAlias && it.isHardwareAccelerated }
            .mapNotNull { c ->
                runCatching { c.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC) }.getOrNull()
            }.filter { MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface in it.colorFormats }
        Formats.candidates.filter { v ->
            caps.any { codec -> runCatching {
                val video = codec.videoCapabilities
                video != null && video.areSizeAndRateSupported(v.width,v.height,v.fps.toDouble()) &&
                    video.bitrateRange.contains(v.bitrate)
            }.getOrDefault(false) }
        }
    }
}

internal class CameraFormats(private val p: Path) {
    private val c = p.owner
    private val activities = c[C.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES].orEmpty().map { it.lower..it.upper }
    private val durations = p.previews.associateWith {
        runCatching { p.map.getOutputMinFrameDuration(SurfaceTexture::class.java,it) }.getOrDefault(0L)
    }
    private val sources = Encoders.supported.mapNotNull { spec ->
        val source = p.previews.filter { size ->
            size.width <= 4096 && size.height <= 3072 &&
                Formats.compatible(spec,Pixels(size.width,size.height),durations.getValue(size),activities)
        }.minByOrNull { it.area } ?: return@mapNotNull null
        spec to source
    }.toMap()

    val high = (p.jpegs + runCatching {
        p.map.getHighResolutionOutputSizes(ImageFormat.JPEG).orEmpty().toList()
    }.getOrDefault(emptyList())).filter { it.area > 13_200_000L &&
        kotlin.math.abs(it.width.toFloat()/it.height-4f/3f)<.008f }.maxByOrNull { it.area }

    private val scenes = c[C.CONTROL_AVAILABLE_SCENE_MODES].orEmptyInts()
    private val useScene = Q.CONTROL_MODE_USE_SCENE_MODE in c[C.CONTROL_AVAILABLE_MODES].orEmptyInts()
    private val focus = c[C.CONTROL_AF_AVAILABLE_MODES].orEmptyInts()
    private val modes = c[C.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES].orEmptyInts()
    private val previewEis = Build.VERSION.SDK_INT >= 33 &&
        Q.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION in modes
    private val eis = (previewEis || Q.CONTROL_VIDEO_STABILIZATION_MODE_ON in modes) &&
        Q.CONTROL_VIDEO_STABILIZATION_MODE in p.keys
    private val profiles = if (Build.VERSION.SDK_INT>=34) runCatching {
        c[C.REQUEST_AVAILABLE_COLOR_SPACE_PROFILES]?.getSupportedColorSpacesForDynamicRange(
            ImageFormat.PRIVATE,android.hardware.camera2.params.DynamicRangeProfiles.STANDARD)
            ?.map { it.name }.orEmpty()
    }.getOrDefault(emptyList()) else emptyList()
    val srgb = "SRGB" in profiles
    val manual = C.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in c[C.REQUEST_AVAILABLE_CAPABILITIES].orEmptyInts() &&
        Q.CONTROL_AE_MODE_OFF in c[C.CONTROL_AE_AVAILABLE_MODES].orEmptyInts() &&
        Q.SENSOR_EXPOSURE_TIME in p.keys && Q.SENSOR_SENSITIVITY in p.keys &&
        c[C.SENSOR_INFO_EXPOSURE_TIME_RANGE]!=null && c[C.SENSOR_INFO_SENSITIVITY_RANGE]!=null
    private val ois = Q.LENS_OPTICAL_STABILIZATION_MODE in p.keys && Q.LENS_OPTICAL_STABILIZATION_MODE_ON in c[C.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION].orEmptyInts()
    val features = Features(
        videos = sources.keys.toList(),
        colors = profiles.joinToString().ifEmpty { "SDR standar HAL" },
        previewEis = previewEis, manual = manual,
        camera8k = p.previews.any { it.width>=7680 && it.height>=4320 },
        tenBit = Build.VERSION.SDK_INT >= 33 &&
            C.REQUEST_AVAILABLE_CAPABILITIES_DYNAMIC_RANGE_TEN_BIT in c[C.REQUEST_AVAILABLE_CAPABILITIES].orEmptyInts(),
        stabilizers = buildList {
            add(Stabilizer.OFF)
            if (eis) add(Stabilizer.EIS)
            if (ois) add(Stabilizer.OIS)
        },
        hdr = useScene && Q.CONTROL_SCENE_MODE_HDR in scenes,
        night = useScene && Q.CONTROL_SCENE_MODE_NIGHT in scenes,
        macro = Q.CONTROL_AF_MODE_MACRO in focus,
        autoFocus = Q.CONTROL_AF_MODE_AUTO in focus,
        fullMp = if (high != null && !p.front && p.physical == null) ((high.area+500000)/1000000).toInt() else 0
    )

    fun video(v: VideoSpec): Geometry {
        val size = sources.getValue(v)
        val stream = Pixels(size.width,size.height)
        val active = p.lens[C.SENSOR_INFO_ACTIVE_ARRAY_SIZE]?.let { Pixels(it.width(),it.height()) } ?: stream
        return Geometry(p.rotation,p.front,stream,stream,active)
    }
}
private fun IntArray?.orEmptyInts() = this ?: IntArray(0)
