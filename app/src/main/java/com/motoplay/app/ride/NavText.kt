package com.motoplay.app.ride

import com.motoplay.app.net.OsmApi
import java.util.Locale
import kotlin.math.roundToInt

/** OSRM manevralarını Türkçe yönlendirme cümlelerine çevirir. */
object NavText {
    private val tr = Locale("tr", "TR")

    fun dir(mod: String?): String = when (mod) {
        "right" -> "sağa"
        "left" -> "sola"
        "slight right" -> "hafif sağa"
        "slight left" -> "hafif sola"
        "sharp right" -> "keskin sağa"
        "sharp left" -> "keskin sola"
        "uturn" -> "geri"
        else -> "düz"
    }

    private fun cap(s: String) = s.replaceFirstChar { it.titlecase(tr) }

    fun action(type: String, mod: String?, exit: Int?): String = when (type) {
        "depart" -> "Yola çıkın"
        "arrive" -> "Hedefe ulaşıyorsunuz"
        "turn" -> when (mod) {
            "uturn" -> "U dönüşü yapın"
            "straight", null -> "Düz devam edin"
            else -> cap(dir(mod)) + " dönün"
        }
        "end of road" -> if (mod == null || mod == "straight") "Yolun sonunda devam edin" else "Yolun sonunda ${dir(mod)} dönün"
        "new name", "continue" -> if (mod == null || mod == "straight") "Düz devam edin" else cap(dir(mod)) + " devam edin"
        "fork" -> when {
            mod?.contains("right") == true -> "Ayrımda sağdan devam edin"
            mod?.contains("left") == true -> "Ayrımda soldan devam edin"
            else -> "Ayrımda düz devam edin"
        }
        "merge" -> "Ana yola katılın"
        "on ramp" -> if (mod == null || mod == "straight") "Bağlantı yoluna girin" else cap(dir(mod)) + " bağlantı yoluna girin"
        "off ramp" -> if (mod == null || mod == "straight") "Çıkıştan çıkın" else cap(dir(mod)) + " çıkıştan çıkın"
        "roundabout", "rotary", "roundabout turn" -> exit?.let { "Dönel kavşaktan $it. çıkıştan çıkın" } ?: "Dönel kavşağa girin"
        "exit roundabout", "exit rotary" -> "Dönel kavşaktan çıkın"
        else -> "Devam edin"
    }

    fun action(s: OsmApi.Step) = action(s.type, s.modifier, s.exit)

    fun street(s: OsmApi.Step): String = listOf(s.name, s.ref).filter { it.isNotBlank() }.distinct().joinToString(" • ")

    fun distText(m: Double): String = when {
        m >= 10_000 -> "%.0f km".format(tr, m / 1000)
        m >= 1000 -> "%.1f km".format(tr, m / 1000)
        m >= 100 -> "${(m / 50).roundToInt() * 50} m"
        else -> "${(m / 10).roundToInt() * 10} m"
    }

    private fun spokenDist(m: Double): String = when {
        m >= 1000 -> "%.1f kilometre".format(tr, m / 1000).replace(",0 ", " ")
        else -> "${((m / 50).roundToInt() * 50).coerceAtLeast(50)} metre"
    }

    fun spoken(dist: Double, s: OsmApi.Step): String {
        val a = action(s)
        val st = street(s)
        val base = if (dist <= 45) a else "${spokenDist(dist)} sonra " + (if (a.startsWith("U ")) a else a.replaceFirstChar { c -> c.lowercase(tr) })
        return if (st.isNotBlank() && s.type != "arrive") "$base, $st" else base
    }

    /** Ok çizimi için açı (derece, sağ pozitif). */
    fun angle(type: String, mod: String?): Float = when {
        type == "arrive" -> 0f
        mod == "uturn" -> 180f
        mod == "sharp right" -> 135f
        mod == "right" -> 90f
        mod == "slight right" -> 40f
        mod == "sharp left" -> -135f
        mod == "left" -> -90f
        mod == "slight left" -> -40f
        else -> 0f
    }
}
