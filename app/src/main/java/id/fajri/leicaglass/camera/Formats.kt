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
internal object Encoders {
    private val encoders by lazy {
        runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter {
            it.isEncoder && !it.isAlias && it.isHardwareAccelerated
        } }.getOrDefault(emptyList())
    }
    val heif by lazy { encoders.any { e -> e.supportedTypes.any { it.equals("image/vnd.android.heic",true) ||
        it.equals(MediaFormat.MIMETYPE_VIDEO_HEVC,true) } } }
    val avc by lazy { supports(MediaFormat.MIMETYPE_VIDEO_AVC) }
    val hevc by lazy { supports(MediaFormat.MIMETYPE_VIDEO_HEVC) }
    private fun supports(mime:String):Map<VideoSpec,Int> {
        val caps = encoders
            .mapNotNull { c ->
                runCatching { c.getCapabilitiesForType(mime) }.getOrNull()
            }.filter { MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface in it.colorFormats }
        return Formats.candidates.mapNotNull { v ->
            val rates=caps.mapNotNull { codec -> runCatching {
                val video=codec.videoCapabilities ?: return@runCatching null
                if (!video.areSizeAndRateSupported(v.width,v.height,v.fps.toDouble())) null
                else video.bitrateRange.clamp(v.bitrate).takeIf { it>=v.bitrate/3 }
            }.getOrNull() }
            rates.minByOrNull { kotlin.math.abs(it-v.bitrate) }?.let { v to it }
        }.toMap()
    }
    fun bitrate(v:VideoSpec, h265:Boolean)=(if(h265) hevc else avc)[v] ?: v.bitrate
}

internal class CameraFormats(private val p: Path) {
    private val c = p.owner
    private val activities = c[C.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES].orEmpty().map { it.lower..it.upper }
        .filter { r -> p.physical==null || p.lens[C.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES]?.any {
            it.upper>=r.last && it.lower<=r.last }!=false }
    private val durations=p.previews.associateWith { size ->
        val direct=runCatching { p.map.getOutputMinFrameDuration(SurfaceTexture::class.java,size) }.getOrDefault(0L)
        if (direct>0L) direct else runCatching {
            p.map.getOutputMinFrameDuration(ImageFormat.PRIVATE,size)
        }.getOrDefault(0L)
    }
    private val highSpeed=runCatching {
        if (p.physical==null && C.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO in
                c[C.REQUEST_AVAILABLE_CAPABILITIES].orEmptyInts()) {
            val advertised=p.map.highSpeedVideoFpsRanges.toSet()
            p.map.highSpeedVideoSizes.associateWith { size ->
                p.map.getHighSpeedVideoFpsRangesFor(size).filter { it in advertised && it.upper==it.lower &&
                    it.upper in 60..120 && it.upper%60==0 }.minByOrNull { it.upper }
            }
        } else emptyMap()
    }.getOrDefault(emptyMap())
    private val sensorControl=p.physical==null && Q.SENSOR_FRAME_DURATION in p.keys &&
        Q.CONTROL_AE_MODE_OFF in c[C.CONTROL_AE_AVAILABLE_MODES].orEmptyInts() &&
        Q.SENSOR_EXPOSURE_TIME in p.keys && Q.SENSOR_SENSITIVITY in p.keys &&
        C.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in c[C.REQUEST_AVAILABLE_CAPABILITIES].orEmptyInts() &&
        c[C.SENSOR_INFO_EXPOSURE_TIME_RANGE]?.lower?.let { it in 1..16_000_000L }==true &&
        c[C.SENSOR_INFO_SENSITIVITY_RANGE]!=null
    private val plans=Formats.candidates.filter { it in Encoders.avc || it in Encoders.hevc }.mapNotNull { spec ->
        val routes=mutableMapOf<FastRoute,android.util.Size>()
        for (size in p.previews.sortedBy { it.area }) {
            if (size.width !in spec.width..4096 || size.height !in spec.height..3072) continue
            val source=Pixels(size.width,size.height)
            val matches=kotlin.math.abs(source.aspect-spec.width.toFloat()/spec.height)<=.008f
            // An oversized 4:3 stream can supply a full 16:9 crop without upscaling.
            if (!matches && (spec.gate!=Gate.WIDE || spec.fps>30 || source.aspect>16f/9f ||
                size.width.toLong()*size.height>spec.width.toLong()*spec.height*2)) continue
            val duration=durations.getValue(size)
            if (spec.fps==60) {
                val hs=highSpeed[size]?.let { listOf(it.lower..it.upper) }.orEmpty()
                for (route in StreamPolicy.candidates(activities,duration,hs,sensorControl))
                    routes.putIfAbsent(route,size)
            } else if (Formats.compatible(spec,if(matches) source else Pixels(spec.width,spec.height),duration,activities)) routes.putIfAbsent(FastRoute.AE,size)
        }
        if (routes.isEmpty()) null else spec to routes.toMap()
    }.toMap()
    fun route(v:VideoSpec, failed:Set<FastRoute>)=FastRoute.entries.firstOrNull { it in plans[v].orEmpty() && it !in failed }
    fun highRange(v:VideoSpec)=plans[v]?.get(FastRoute.BURST)?.let { highSpeed[it] }
    val diagnostics by lazy {
        buildString {
            append("Rentang AE · $activities\n")
            for (size in p.previews.filter { it.width==1920 && it.height==1080 || it.width==3840 && it.height==2160 }) {
                append("$size · ${durations[size]} ns · HS ${highSpeed[size] ?: "—"}\n")
            }
        }
    }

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
    val faceMode = c[C.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES].orEmptyInts().firstOrNull {
        it==Q.STATISTICS_FACE_DETECT_MODE_SIMPLE || it==Q.STATISTICS_FACE_DETECT_MODE_FULL
    }
    val features = Features(
        heif=Encoders.heif, needsHevc=plans.keys.filterNot { it in Encoders.avc },
        hevc=plans.keys.filter { it in Encoders.hevc },
        hdrPlus=if(Build.VERSION.SDK_INT>=33 && !p.front && p.physical==null)
            HdrPath.available(p,plans.keys.filter { it in Encoders.hevc && FastRoute.AE in plans.getValue(it) }) else emptyList(),
        faceFocus=faceMode!=null && (c[C.CONTROL_MAX_REGIONS_AF] ?: 0)>0 &&
            Q.STATISTICS_FACE_DETECT_MODE in p.keys && Q.CONTROL_AF_REGIONS in p.keys,
        banding=Band.entries.filter { Q.CONTROL_AE_ANTIBANDING_MODE in p.keys &&
            it.code in c[C.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES].orEmptyInts() },
        videos = plans.keys.toList(),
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

    fun video(v: VideoSpec,route:FastRoute): Geometry {
        val size = plans.getValue(v).getValue(route)
        val stream = Pixels(size.width,size.height)
        val active = p.lens[C.SENSOR_INFO_ACTIVE_ARRAY_SIZE]?.let { Pixels(it.width(),it.height()) } ?: stream
        return Geometry(p.rotation,p.front,stream,stream,active)
    }
}
private fun IntArray?.orEmptyInts() = this ?: IntArray(0)
