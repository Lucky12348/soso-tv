package tv.own.owntv.soso.matches

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import tv.own.owntv.R
import tv.own.owntv.core.sports.model.Sport

/**
 * The competitions one can follow, in the order they are listed. [key] is the name the core library has for
 * each. [national] is for those played by countries.
 */
enum class Competition(val key: String, @StringRes val title: Int, @DrawableRes val flag: Int? = null, val color: Color = Color(0xFF4A5468), val usual: Boolean = false, val national: Boolean = false) {
    LIGUE_1("soccer/fra.1", R.string.soso_cup_ligue_1, R.drawable.soso_flag_fr, usual = true),
    CHAMPIONS("soccer/uefa.champions", R.string.soso_cup_champions, color = Color(0xFF3F4FC4), usual = true),
    EUROPA("soccer/uefa.europa", R.string.soso_cup_europa, color = Color(0xFFD9732F), usual = true),
    PREMIER_LEAGUE("soccer/eng.1", R.string.soso_cup_premier_league, R.drawable.soso_flag_gb, usual = true),
    LIGA("soccer/esp.1", R.string.soso_cup_liga, R.drawable.soso_flag_es, usual = true),
    SERIE_A("soccer/ita.1", R.string.soso_cup_serie_a, R.drawable.soso_flag_it, usual = true),
    BUNDESLIGA("soccer/ger.1", R.string.soso_cup_bundesliga, R.drawable.soso_flag_de, usual = true),
    COUPE_DE_FRANCE("soccer/fra.coupe_de_france", R.string.soso_cup_coupe_de_france, R.drawable.soso_flag_fr, usual = true),
    AFRICA("soccer/caf.nations", R.string.soso_cup_africa, color = Color(0xFF2E9E5B), usual = true, national = true),
    WORLD("soccer/fifa.world", R.string.soso_cup_world, color = Color(0xFFB8802C), usual = true, national = true),
    EURO("soccer/uefa.euro", R.string.soso_cup_euro, color = Color(0xFF2F7BD9), usual = true, national = true),
    NATIONS("soccer/uefa.nations", R.string.soso_cup_nations, color = Color(0xFF128C93), usual = true, national = true),
    WORLD_EUROPE("soccer/fifa.worldq.uefa", R.string.soso_cup_world_europe, color = Color(0xFF8A4FD0), national = true),
    WORLD_AFRICA("soccer/fifa.worldq.caf", R.string.soso_cup_world_africa, color = Color(0xFF9A6B3F), national = true),
    FRIENDLY("soccer/fifa.friendly", R.string.soso_cup_friendly, color = Color(0xFF5A6FA8), national = true),
    CONFERENCE("soccer/uefa.europa.conf", R.string.soso_cup_conference, color = Color(0xFF2E9E5B)),
    LIGUE_2("soccer/fra.2", R.string.soso_cup_ligue_2, R.drawable.soso_flag_fr),
    PORTUGAL("soccer/por.1", R.string.soso_cup_portugal, R.drawable.soso_flag_pt),
    BELGIUM("soccer/bel.1", R.string.soso_cup_belgium, R.drawable.soso_flag_be),
    TURKEY("soccer/tur.1", R.string.soso_cup_turkey, R.drawable.soso_flag_tr),
    SAUDI("soccer/ksa.1", R.string.soso_cup_saudi, R.drawable.soso_flag_sa),
    AFRICA_CLUBS("soccer/caf.champions", R.string.soso_cup_africa_clubs, color = Color(0xFFC4314B)),
    NBA("basketball/nba", R.string.soso_cup_nba, R.drawable.soso_flag_us),
    F1("racing/f1", R.string.soso_cup_f1, color = Color(0xFFC4314B)),
    TOP_14("rugby/270559", R.string.soso_cup_top_14, R.drawable.soso_flag_fr),
    CHAMPIONS_CUP("rugby/271937", R.string.soso_cup_champions_cup, color = Color(0xFF3F4FC4)),
    SIX_NATIONS("rugby/180659", R.string.soso_cup_six_nations, color = Color(0xFF2E9E5B), national = true),
    ATP("tennis/atp", R.string.soso_cup_atp, color = Color(0xFF2F7BD9)),
    WTA("tennis/wta", R.string.soso_cup_wta, color = Color(0xFF8A4FD0)),
    UFC("mma/ufc", R.string.soso_cup_ufc, color = Color(0xFFC4314B)),
    ;

    val sport: Sport get() = Sport.ofPath(key.substringBefore('/')) ?: Sport.SOCCER

    companion object {
        val Usual: List<Competition> = entries.filter { it.usual }
        private val byKey = entries.associateBy { it.key }

        fun of(key: String): Competition? = byKey[key]
    }
}
