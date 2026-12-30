package id.jristudio.leicaish.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics as C
import android.hardware.camera2.params.DynamicRangeProfiles as DR
import android.media.CamcorderProfile
import android.media.EncoderProfiles
import android.media.MediaRecorder
import android.location.Location
import androidx.annotation.RequiresApi
import id.jristudio.leicaish.model.VideoSpec
import java.io.File

/** Only select a real OEM HDR10+ profile that permits a simultaneous SDR viewfinder. */
@RequiresApi(33)
internal object HdrPath {
    private fun profiles(id:String) = listOf(CamcorderProfile.QUALITY_720P,CamcorderProfile.QUALITY_1080P,
        CamcorderProfile.QUALITY_2160P,CamcorderProfile.QUALITY_HIGH).flatMap { q ->
        runCatching { CamcorderProfile.getAll(id,q)?.videoProfiles.orEmpty() }.getOrDefault(emptyList())
    }.filter { it.codec==MediaRecorder.VideoEncoder.HEVC && it.bitDepth==10 &&
        it.hdrFormat==EncoderProfiles.VideoProfile.HDR_HDR10PLUS }

    private fun EncoderProfiles.VideoProfile.matches(s:VideoSpec) =
        width==s.width && height==s.height && frameRate==s.fps

    fun available(p:Path, candidates:List<VideoSpec>):List<VideoSpec> {
        val dr=p.owner[C.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES] ?: return emptyList()
        return runCatching {
            if (DR.HDR10_PLUS !in dr.supportedProfiles) return emptyList()
            fun permits(a:Long,b:Long) = dr.getProfileCaptureRequestConstraints(a).let { it.isEmpty() || b in it }
            if(!permits(DR.STANDARD,DR.HDR10_PLUS) || !permits(DR.HDR10_PLUS,DR.STANDARD)) return emptyList()
            val list=profiles(p.id)
            val sizes=p.map.getOutputSizes(MediaRecorder::class.java).orEmpty()
            candidates.filter { s -> list.any { it.matches(s) } && sizes.any {it.width==s.width && it.height==s.height} }
        }.getOrDefault(emptyList())
    }

    fun prepare(app:Context, file:File, id:String, spec:VideoSpec, rotation:Int, audio:Boolean, gps:Location?):MediaRecorder {
        val video=profiles(id).first { it.matches(spec) }
        val recorder=MediaRecorder(app)
        try {
            with(recorder) {
                if(audio) setAudioSource(MediaRecorder.AudioSource.CAMCORDER)
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setVideoProfile(video)
                if(audio) {
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioEncodingBitRate(128000)
                    setAudioSamplingRate(48000)
                }
                setOrientationHint(rotation)
                gps?.let { setLocation(it.latitude.toFloat(),it.longitude.toFloat()) }
                setOutputFile(file)
                prepare()
            }
        } catch(e:Exception) {
            recorder.release()
            throw e
        }
        return recorder
    }
}
