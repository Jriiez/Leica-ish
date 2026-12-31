package id.jristudio.leicaish.model

import android.content.Context

class SettingsStore(context: Context) {
    private val p = context.getSharedPreferences("glass.v1", Context.MODE_PRIVATE)
    private inline fun <reified E: Enum<E>> choice(key: String, default: E): E =
        enumValues<E>().firstOrNull { it.name == p.getString(key, null) } ?: default

    fun load(): Preferences {
        val d = Preferences()
        val g = d.glass
        val t = d.grade
        // Pertahankan setelan kustom dan Matte/Classic. Migrasikan trio bawaan Liquid 0.1.
        if (!p.contains("materialV2")) {
            val edit = p.edit().putBoolean("materialV2",true)
            if (p.getString("finish",null) == Finish.LIQUID.name &&
                p.getFloat("blur",0f)==.50f && p.getFloat("bend",0f)==.36f &&
                p.getFloat("rim",0f)==.58f) {
                edit.remove("blur").remove("bend").remove("rim")
            }
            edit.apply()
        }
        return Preferences(
            grade = Grade(choice("look", t.look), p.getFloat("contrast", t.contrast),
                p.getFloat("vignette", t.vignette), p.getFloat("grain", t.grain),
                p.getFloat("warmth", 0f), p.getFloat("tint", 0f),curve = p.getFloat("curve",0f),
                lut = choice("lut",LutKind.OFF),tone=p.getFloat("tone",0f),strength=p.getFloat("strength",1f),
                style=choice("style",Style.STANDARD)),
            glass = Glass(choice("finish", g.finish), p.getFloat("blur", g.blur),
                p.getFloat("bend", g.bend), p.getFloat("rim", g.rim), choice("edge", g.edge),
                p.getBoolean("tilt", true), p.getBoolean("guard", true), p.getInt("threshold",20),
                p.getFloat("glassTint",g.tint).coerceIn(0f,1f),choice("cameraUi",g.ui)),
            mark=MarkStyle(choice("markTemplate",Template.REG_LEFT),p.getFloat("markH",1f).coerceIn(.6f,1.6f),
                p.getFloat("markW",.91f).coerceIn(.48f,1f),p.getFloat("markR",1f).coerceIn(0f,1f)),
            live=LiveOptions(p.getInt("liveDs",30).coerceIn(15,30),choice("liveStab",LiveStab.STANDARD)),
            frame = choice("frame", d.frame),
            grid = p.getBoolean("grid", false), level = p.getBoolean("level", false),
            zebras = p.getBoolean("zebras", false), peaking = p.getBoolean("peaking", false),
            watermark = p.getBoolean("mark", false), prefer60 = p.getBoolean("fps", false),
            corners = p.getBoolean("corners",false), histogram = p.getBoolean("histogram",false),
            assist = p.getBoolean("assist",false), order = p.getString("order",null).orEmpty(),
            video = VideoSpec(choice("quality",Quality.FHD),p.getInt("rate",30),choice("gate",Gate.WIDE)),
            flat = p.getBoolean("flat",false),
            options=StudioOptions(
                heif=p.getBoolean("heif",false),
                high=p.getBoolean("high",true),
                mm=p.getInt("mm",0),
                trackingPhoto=p.getBoolean("trackingPhoto",false),
                trackingVideo=p.getBoolean("trackingVideo",false),
                shutter=choice("shutter",Shutter.BUTTON),
                hevc=p.getBoolean("hevc",false),
                hdrPlus=p.getBoolean("hdrPlus",false),
                autoRate=p.getBoolean("autoRate",true),
                tags=p.getBoolean("tags",true),
                center=p.getBoolean("center",false),
                dim=p.getBoolean("dim",false),
                mirror=p.getBoolean("mirror",true),
                volume=choice("volume",Volume.CAPTURE),
                rememberMode=p.getBoolean("rememberMode",false),
                lastMode=choice("lastMode",Mode.PHOTO),
                sound=p.getBoolean("sound",false),
                film=p.getBoolean("film",true),
                band=choice("band",Band.AUTO),
                location=p.getBoolean("location",false)
            )
        )
    }

    fun save(s: Preferences) {
        val g = s.glass
        val t = s.grade
        p.edit().putFloat("curve",t.curve)
            .putFloat("strength",t.strength).putFloat("tone",t.tone).putString("style",t.style.name)
            .putBoolean("heif",s.options.heif)
            .putBoolean("high",s.options.high)
            .putInt("mm",s.options.mm)
            .putBoolean("trackingPhoto",s.options.trackingPhoto)
            .putBoolean("trackingVideo",s.options.trackingVideo)
            .putString("shutter",s.options.shutter.name)
            .putBoolean("hevc",s.options.hevc)
            .putBoolean("hdrPlus",s.options.hdrPlus)
            .putBoolean("autoRate",s.options.autoRate)
            .putBoolean("tags",s.options.tags)
            .putBoolean("center",s.options.center)
            .putBoolean("dim",s.options.dim)
            .putBoolean("mirror",s.options.mirror)
            .putString("volume",s.options.volume.name)
            .putBoolean("rememberMode",s.options.rememberMode)
            .putString("lastMode",s.options.lastMode.name)
            .putBoolean("sound",s.options.sound)
            .putBoolean("film",s.options.film)
            .putString("band",s.options.band.name)
            .putBoolean("location",s.options.location)
            .putString("lut",t.lut.name)
            .putBoolean("corners",s.corners).putBoolean("histogram",s.histogram)
            .putBoolean("assist",s.assist).putString("order",s.order)
            .putString("quality",s.video.quality.name).putInt("rate",s.video.fps)
            .putString("gate",s.video.gate.name).putBoolean("flat",s.flat)
            .putString("look", t.look.name).putFloat("contrast", t.contrast)
            .putFloat("vignette", t.vignette).putFloat("grain", t.grain)
            .putFloat("warmth", t.warmth).putFloat("tint", t.tint)
            .putString("finish", g.finish.name).putFloat("blur", g.blur)
            .putFloat("bend", g.bend).putFloat("rim", g.rim).putString("edge", g.edge.name)
            .putBoolean("tilt", g.tilt).putBoolean("guard", g.guard).putInt("threshold", g.threshold)
            .putString("frame", s.frame.name).putBoolean("grid", s.grid).putBoolean("level", s.level)
            .putBoolean("zebras", s.zebras).putBoolean("peaking", s.peaking)
            .putFloat("glassTint",g.tint).putString("cameraUi",g.ui.name)
            .putString("markTemplate",s.mark.template.name).putFloat("markH",s.mark.height)
            .putFloat("markW",s.mark.width).putFloat("markR",s.mark.round)
            .putInt("liveDs",s.live.tenths).putString("liveStab",s.live.stabilization.name)
            .putBoolean("mark", s.watermark).putBoolean("fps", s.prefer60).apply()
    }
}
