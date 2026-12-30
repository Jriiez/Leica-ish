package id.jristudio.leicaish.model

import kotlin.math.abs

enum class RouteType(val title: String) {
    RATIO("1 · Zoom ratio logis"), PHYSICAL("2 · Sensor fisik"),
    DIRECT("3 · ID publik"), PROBE("3 · ID numerik")
}

/** Perbandingan sensor memakai mm fisik dan ekuivalen sudut pandang diagonal. */
data class Optic(val id: String, val mm: Float, val equiv: Float)
data class Candidate(val type: RouteType, val optic: Optic)
object UltraPolicy {
    val probes = listOf("2","3","4","21")

    fun rank(wide: Optic, minRatio: Float?, choices: List<Candidate>): List<Candidate> {
        val options = choices.filter {
            val o = it.optic
            val smaller = o.mm > 0f && wide.mm > 0f && o.mm < wide.mm*.98f
            val known = o.equiv > 0f && wide.equiv > 0f
            // Jangan pilih kamera makro hanya karena fokus fisiknya pendek.
            val wider = known && o.equiv < wide.equiv*.97f
            (wider || (!known && smaller)) && o.id != wide.id
        }.distinctBy { it.type to it.optic.id }.sortedWith(
            compareBy<Candidate> { it.type.ordinal }
                .thenBy { it.optic.mm.takeIf { n -> n > 0f } ?: Float.MAX_VALUE }
                .thenBy { it.optic.equiv }
                .thenBy { it.optic.id }
        )
        return if (minRatio != null && minRatio > 0f && minRatio < 1f)
            listOf(Candidate(RouteType.RATIO,wide)) + options else options
    }

    fun ratioTarget(zoom: Float, minimum: Float): Float = zoom.coerceAtLeast(minimum)
    fun matches(target: Float, result: Float?): Boolean =
        result != null && result > 0f && result < 1f && abs(result-target) <= .045f
}

