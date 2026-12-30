package id.fajri.leicaglass.model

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
                lut = choice("lut",LutKind.OFF)),
            glass = Glass(choice("finish", g.finish), p.getFloat("blur", g.blur),
                p.getFloat("bend", g.bend), p.getFloat("rim", g.rim), choice("edge", g.edge),
                p.getBoolean("tilt", true), p.getBoolean("guard", true), p.getInt("threshold", 20)),
            frame = choice("frame", d.frame),
            grid = p.getBoolean("grid", false), level = p.getBoolean("level", false),
            zebras = p.getBoolean("zebras", false), peaking = p.getBoolean("peaking", false),
            watermark = p.getBoolean("mark", false), prefer60 = p.getBoolean("fps", false),
            corners = p.getBoolean("corners",false), histogram = p.getBoolean("histogram",false),
            assist = p.getBoolean("assist",false), order = p.getString("order",null).orEmpty(),
            video = VideoSpec(choice("quality",Quality.FHD),p.getInt("rate",30),choice("gate",Gate.WIDE)),
            flat = p.getBoolean("flat",false)
        )
    }

    fun save(s: Preferences) {
        val g = s.glass
        val t = s.grade
        p.edit().putFloat("curve",t.curve).putString("lut",t.lut.name)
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
            .putBoolean("mark", s.watermark).putBoolean("fps", s.prefer60).apply()
    }
}
