package id.jristudio.leicaish.camera

import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics as C
import android.hardware.camera2.CaptureRequest as Q
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaRecorder
import android.util.Size
import android.os.Build
import id.jristudio.leicaish.model.*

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
                // MediaTek and Qualcomm may understate the maximum rate. The
                // recorder's prepare/start is the definitive check for 60 fps.
                val fits=if(v.fps==60 || v.quality==Quality.FHD && v.gate==Gate.WIDE && v.fps==30)
                    video.isSizeSupported(v.width,v.height)
                    else video.areSizeAndRateSupported(v.width,v.height,v.fps.toDouble())
                if (!fits) null else video.bitrateRange.clamp(v.bitrate).takeIf { v.fps==60 || it>=v.bitrate/3 }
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
        val privateNs=runCatching { p.map.getOutputMinFrameDuration(ImageFormat.PRIVATE,size) }.getOrDefault(0L)
        StreamPolicy.minimumNs(direct,privateNs)
    }
    // A recorder profile is supporting evidence, never a replacement for a matching
    // PRIVATE size, camera control path and hardware surface encoder.
    private val profiles60 by lazy {
        if (Build.VERSION.SDK_INT < 31 || p.physical!=null) emptySet()
        else listOf(android.media.CamcorderProfile.QUALITY_1080P,android.media.CamcorderProfile.QUALITY_2160P)
            .flatMap { quality -> runCatching {
                android.media.CamcorderProfile.getAll(p.id,quality)?.videoProfiles.orEmpty()
                    .filter { it.frameRate==60 }.map { android.util.Size(it.width,it.height) }
            }.getOrDefault(emptyList()) }.toSet()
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
    private val fhdSources=run {
        fun Array<Size>?.pixels()=orEmpty().map { Pixels(it.width,it.height) }
        val textures=runCatching { p.map.getOutputSizes(SurfaceTexture::class.java).pixels() }.getOrDefault(emptyList())
        val recorders=runCatching { p.map.getOutputSizes(MediaRecorder::class.java).pixels() }.getOrDefault(emptyList())
        StreamPolicy.fhdInputs(textures.ifEmpty { p.previews.map { Pixels(it.width,it.height) } },recorders)
            .map { Size(it.w,it.h) }
    }
    private fun inputs(spec:VideoSpec)=if(spec.quality==Quality.FHD && spec.gate==Gate.WIDE) fhdSources else null

    // A valid camera input unlocks a direct 60 fps trial even if the encoder
    // omits the combination. Never invent a size the camera cannot feed.
    private val plans=Formats.candidates.filter { it.fps==60 || it in Encoders.avc || it in Encoders.hevc }.mapNotNull { spec ->
        val routes=mutableMapOf<FastRoute,android.util.Size>()
        val fhd=inputs(spec)
        for (size in fhd ?: p.previews.sortedBy { it.area }) {
            if (fhd==null && (size.width !in spec.width..4096 || size.height !in spec.height..3072)) continue
            val source=Pixels(size.width,size.height)
            val matches=kotlin.math.abs(source.aspect-spec.width.toFloat()/spec.height)<=.008f
            // An oversized 4:3 stream can supply a full 16:9 crop without upscaling.
            if (fhd==null && !matches && (spec.gate!=Gate.WIDE || spec.fps>30 || source.aspect>16f/9f ||
                size.width.toLong()*size.height>spec.width.toLong()*spec.height*2)) continue
            val duration=durations[size] ?: 0L
            if (spec.fps==60) {
                val hs=highSpeed[size]?.let { listOf(it.lower..it.upper) }.orEmpty()
                val proof=size in profiles60 || runCatching {
                    p.map.getOutputMinFrameDuration(android.media.MediaRecorder::class.java,size) in 1L..17_050_000L
                }.getOrDefault(false)
                for (route in StreamPolicy.attempts60(activities,duration,hs,sensorControl,proof))
                    routes.putIfAbsent(route,size)
            } else if (fhd!=null && (spec.fps==30 || activities.any { 24 in it && it.last<=30 }) ||
                fhd==null && Formats.compatible(spec,if(matches) source else Pixels(spec.width,spec.height),duration,activities)) routes.putIfAbsent(FastRoute.AE,size)
        }
        if (routes.isEmpty()) null else spec to routes.toMap()
    }.toMap()
    val ae60=android.util.Range(60,60)
    fun nextFhdSource(v:VideoSpec,index:Int):Size? = inputs(v)?.take(3)?.getOrNull(index+1)
    fun route(v:VideoSpec, failed:Set<FastRoute>):FastRoute? {
        // Fixed AE has priority. A variable range may slow down in the dark.
        val order=if(v.fps==60 && (60..60) !in activities) listOf(FastRoute.BURST,FastRoute.SENSOR,FastRoute.AE)
            else FastRoute.entries
        return order.firstOrNull { it in plans[v].orEmpty() && it !in failed }
    }
    fun highRange(v:VideoSpec)=plans[v]?.get(FastRoute.BURST)?.let { highSpeed[it] }
    val diagnostics by lazy {
        buildString {
            append("Rentang AE · $activities\n")
            append("Sumber 1080p · ${fhdSources.take(3)}\n")
            append("Target 60 fps · "+plans.filterKeys { it.fps==60 && it.gate==Gate.WIDE }.entries.joinToString { "${it.key.quality.short}p ${it.value.keys}" }.ifEmpty { "tidak tersedia" }+"\n")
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
        .filter { mode -> p.physical==null || p.lens[C.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES]?.contains(mode)==true }
    private val previewEis = Build.VERSION.SDK_INT >= 33 && Q.CONTROL_VIDEO_STABILIZATION_MODE in p.keys &&
        Q.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION in modes
    private val eis = Q.CONTROL_VIDEO_STABILIZATION_MODE_ON in modes &&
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
    private val ois = Q.LENS_OPTICAL_STABILIZATION_MODE in p.keys && Q.LENS_OPTICAL_STABILIZATION_MODE_ON in c[C.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION].orEmptyInts() &&
        (p.physical==null || p.lens[C.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION]?.contains(Q.LENS_OPTICAL_STABILIZATION_MODE_ON)==true)
    val faceMode = c[C.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES].orEmptyInts().firstOrNull {
        it==Q.STATISTICS_FACE_DETECT_MODE_SIMPLE || it==Q.STATISTICS_FACE_DETECT_MODE_FULL
    }
    val features = Features(
        heif=Encoders.heif, needsHevc=plans.keys.filter { it !in Encoders.avc && it in Encoders.hevc },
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
            if (previewEis) add(Stabilizer.SUPER)
            if (ois) add(Stabilizer.OIS)
        },
        hdr = useScene && Q.CONTROL_SCENE_MODE_HDR in scenes,
        night = useScene && Q.CONTROL_SCENE_MODE_NIGHT in scenes,
        macro = Q.CONTROL_AF_MODE_MACRO in focus,
        autoFocus = Q.CONTROL_AF_MODE_AUTO in focus,
        fullMp = if (high != null && !p.front && p.physical == null) ((high.area+500000)/1000000).toInt() else 0
    )

    fun video(v: VideoSpec,route:FastRoute,sourceIndex:Int=0): Geometry {
        val size = if(route==FastRoute.AE && sourceIndex>0) checkNotNull(inputs(v))[sourceIndex]
                   else plans.getValue(v).getValue(route)
        val stream = Pixels(size.width,size.height)
        val active = p.lens[C.SENSOR_INFO_ACTIVE_ARRAY_SIZE]?.let { Pixels(it.width(),it.height()) } ?: stream
        return Geometry(p.rotation,p.front,stream,stream,active)
    }
}
private fun IntArray?.orEmptyInts() = this ?: IntArray(0)
