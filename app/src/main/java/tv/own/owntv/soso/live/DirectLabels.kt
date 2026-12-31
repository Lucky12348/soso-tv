package tv.own.owntv.soso.live

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.util.Locale
import tv.own.owntv.R
import tv.own.owntv.soso.sort.Bouquet
import tv.own.owntv.soso.sort.CategorySorter
import tv.own.owntv.soso.sort.Country
import tv.own.owntv.soso.sort.DirectPage
import tv.own.owntv.soso.sort.DirectRow
import tv.own.owntv.soso.sort.Quality
import tv.own.owntv.soso.sort.Region
import tv.own.owntv.soso.sort.Shelf
import tv.own.owntv.soso.sort.Theme
import tv.own.owntv.soso.ui.SosoIcon

/** What stands before a name: a round picture, or a drawing. */
sealed interface DirectArt {
    data class Picture(@DrawableRes val id: Int) : DirectArt
    data class Drawing(val icon: SosoIcon) : DirectArt
}

@Composable
fun titleOf(page: DirectPage): String = when (page) {
    DirectPage.First -> stringResource(R.string.soso_home_direct)
    DirectPage.Everything -> stringResource(R.string.soso_direct_everything)
    is DirectPage.InRegion -> stringResource(nameOf(page.region))
    is DirectPage.InCountry -> nameOf(page.country)
    is DirectPage.Channels -> when (val from = page.from) {
        Bouquet.Favorites -> stringResource(R.string.soso_direct_favorites)
        is Bouquet.OnShelf -> nameOf(from.shelf)
        is Bouquet.Whole -> nameOf(from.country)
        is Bouquet.Culture -> stringResource(R.string.soso_theme_culture)
        is Bouquet.Category -> from.name
    }
}

/** The name of [row] as listed on [page]. */
@Composable
fun titleOf(row: DirectRow, page: DirectPage): String =
    if (page is DirectPage.InCountry && row.opens == DirectPage.Channels(Bouquet.Whole(page.country))) {
        stringResource(R.string.soso_direct_whole_country)
    } else {
        titleOf(row.opens)
    }

@Composable
fun subtitleOf(row: DirectRow): String? = when (row.opens) {
    DirectPage.Everything -> stringResource(R.string.soso_direct_everything_sub)
    is DirectPage.InRegion -> {
        val names = row.countries.take(6).map { nameOf(it) }
        names.joinToString(", ").ifEmpty { null }
    }
    else -> null
}

fun artOf(row: DirectRow): DirectArt = when (val page = row.opens) {
    DirectPage.First, DirectPage.Everything -> DirectArt.Drawing(SosoIcon.STACK)
    is DirectPage.InRegion -> DirectArt.Picture(pictureOf(page.region))
    is DirectPage.InCountry -> DirectArt.Picture(flagOf(page.country))
    is DirectPage.Channels -> when (val from = page.from) {
        Bouquet.Favorites -> DirectArt.Drawing(SosoIcon.STAR)
        is Bouquet.OnShelf -> artOf(from.shelf)
        is Bouquet.Whole -> DirectArt.Picture(flagOf(from.country))
        is Bouquet.Culture -> DirectArt.Drawing(drawingOf(Theme.CULTURE))
        is Bouquet.Category -> DirectArt.Drawing(drawingOf(CategorySorter.live(from.name).theme))
    }
}

fun artOf(shelf: Shelf): DirectArt {
    val country = shelf.country
    val theme = shelf.theme
    return if (country != null && (theme == null || theme == Theme.GENERAL || theme == Theme.NEWS)) DirectArt.Picture(flagOf(country))
    else DirectArt.Drawing(drawingOf(theme ?: Theme.GENERAL))
}

private fun drawingOf(theme: Theme): SosoIcon = when (theme) {
    Theme.NEWS -> SosoIcon.NEWS
    Theme.SPORT, Theme.EVENTS -> SosoIcon.BALL
    Theme.CINEMA -> SosoIcon.FILM
    Theme.DOCUMENTARY -> SosoIcon.GLOBE
    Theme.KIDS -> SosoIcon.BALLOON
    Theme.MUSIC -> SosoIcon.NOTE
    Theme.CULTURE -> SosoIcon.PEOPLE
    Theme.ENTERTAINMENT -> SosoIcon.SERIES
    Theme.GENERAL, Theme.REGIONAL, Theme.OTHER -> SosoIcon.TV
}

@Composable
fun nameOf(shelf: Shelf): String = when (shelf) {
    Shelf.FRANCE -> stringResource(R.string.soso_direct_shelf_france)
    Shelf.FRANCE_NEWS -> stringResource(R.string.soso_direct_shelf_news)
    Shelf.FRANCE_SPORT -> stringResource(R.string.soso_direct_shelf_sport)
    Shelf.CINEMA -> stringResource(R.string.soso_direct_shelf_cinema)
    Shelf.DOCUMENTARY -> stringResource(R.string.soso_direct_shelf_documentary)
    Shelf.FRANCE_KIDS -> stringResource(R.string.soso_direct_shelf_kids)
    Shelf.FRANCE_ENTERTAINMENT -> stringResource(R.string.soso_direct_shelf_entertainment)
    Shelf.MOROCCO -> stringResource(R.string.soso_direct_shelf_morocco)
    Shelf.ARAB_NEWS -> stringResource(R.string.soso_direct_shelf_arab_news)
    Shelf.ARAB_SPORT -> stringResource(R.string.soso_direct_shelf_arab_sport)
    Shelf.ARAB_KIDS -> stringResource(R.string.soso_direct_shelf_arab_kids)
    Shelf.ALGERIA, Shelf.TUNISIA, Shelf.EGYPT, Shelf.LEBANON, Shelf.BELGIUM, Shelf.SWITZERLAND, Shelf.QUEBEC, Shelf.SENEGAL ->
        shelf.country?.let { nameOf(it) }.orEmpty()
}

@StringRes
private fun nameOf(region: Region): Int = when (region) {
    Region.EUROPE -> R.string.soso_region_europe
    Region.MAGHREB -> R.string.soso_region_maghreb
    Region.MIDDLE_EAST -> R.string.soso_region_middle_east
    Region.AFRICA -> R.string.soso_region_africa
    Region.AMERICAS -> R.string.soso_region_americas
    Region.ASIA -> R.string.soso_region_asia
    Region.THEMES -> R.string.soso_region_themes
}

@DrawableRes
private fun pictureOf(region: Region): Int = when (region) {
    Region.EUROPE -> R.drawable.soso_scene_montagne
    Region.MAGHREB -> R.drawable.soso_scene_medina
    Region.MIDDLE_EAST -> R.drawable.soso_scene_desert
    Region.AFRICA -> R.drawable.soso_scene_mer
    Region.AMERICAS -> R.drawable.soso_scene_ville
    Region.ASIA -> R.drawable.soso_scene_lanternes
    Region.THEMES -> R.drawable.soso_scene_concert
}

@Composable
private fun nameOf(country: Country): String = when (country) {
    Country.QUEBEC -> stringResource(R.string.soso_country_quebec)
    Country.EX_YUGOSLAVIA -> stringResource(R.string.soso_country_ex_yugoslavia)
    Country.KURDISTAN -> stringResource(R.string.soso_country_kurdistan)
    Country.LATIN_AMERICA -> stringResource(R.string.soso_country_latin_america)
    // The system knows the other names; in French, like the rest of these screens.
    else -> Locale.Builder().setRegion(country.iso.uppercase(Locale.ROOT)).build()
        .getDisplayCountry(Locale.FRENCH)
}

@StringRes
fun nameOf(quality: Quality): Int = when (quality) {
    Quality.UHD -> R.string.soso_quality_uhd
    Quality.FHD -> R.string.soso_quality_fhd
    Quality.HD -> R.string.soso_quality_hd
    Quality.SD -> R.string.soso_quality_sd
    Quality.EIGHT_K -> R.string.soso_quality_8k
    Quality.UNKNOWN -> R.string.soso_quality_unknown
}

@DrawableRes
private fun flagOf(country: Country): Int = when (country.iso) {
    "fr" -> R.drawable.soso_flag_fr
    "be" -> R.drawable.soso_flag_be
    "ch" -> R.drawable.soso_flag_ch
    "es" -> R.drawable.soso_flag_es
    "pt" -> R.drawable.soso_flag_pt
    "it" -> R.drawable.soso_flag_it
    "de" -> R.drawable.soso_flag_de
    "at" -> R.drawable.soso_flag_at
    "nl" -> R.drawable.soso_flag_nl
    "gb" -> R.drawable.soso_flag_gb
    "ie" -> R.drawable.soso_flag_ie
    "gr" -> R.drawable.soso_flag_gr
    "pl" -> R.drawable.soso_flag_pl
    "ro" -> R.drawable.soso_flag_ro
    "se" -> R.drawable.soso_flag_se
    "no" -> R.drawable.soso_flag_no
    "dk" -> R.drawable.soso_flag_dk
    "fi" -> R.drawable.soso_flag_fi
    "is" -> R.drawable.soso_flag_is
    "al" -> R.drawable.soso_flag_al
    "rs" -> R.drawable.soso_flag_rs
    "bg" -> R.drawable.soso_flag_bg
    "hu" -> R.drawable.soso_flag_hu
    "ru" -> R.drawable.soso_flag_ru
    "ua" -> R.drawable.soso_flag_ua
    "tr" -> R.drawable.soso_flag_tr
    "ma" -> R.drawable.soso_flag_ma
    "dz" -> R.drawable.soso_flag_dz
    "tn" -> R.drawable.soso_flag_tn
    "ly" -> R.drawable.soso_flag_ly
    "mr" -> R.drawable.soso_flag_mr
    "eg" -> R.drawable.soso_flag_eg
    "sa" -> R.drawable.soso_flag_sa
    "ae" -> R.drawable.soso_flag_ae
    "qa" -> R.drawable.soso_flag_qa
    "kw" -> R.drawable.soso_flag_kw
    "bh" -> R.drawable.soso_flag_bh
    "om" -> R.drawable.soso_flag_om
    "ye" -> R.drawable.soso_flag_ye
    "lb" -> R.drawable.soso_flag_lb
    "sy" -> R.drawable.soso_flag_sy
    "jo" -> R.drawable.soso_flag_jo
    "ps" -> R.drawable.soso_flag_ps
    "iq" -> R.drawable.soso_flag_iq
    "sd" -> R.drawable.soso_flag_sd
    "ir" -> R.drawable.soso_flag_ir
    "il" -> R.drawable.soso_flag_il
    "sn" -> R.drawable.soso_flag_sn
    "ci" -> R.drawable.soso_flag_ci
    "cm" -> R.drawable.soso_flag_cm
    "ml" -> R.drawable.soso_flag_ml
    "ng" -> R.drawable.soso_flag_ng
    "za" -> R.drawable.soso_flag_za
    "so" -> R.drawable.soso_flag_so
    "ug" -> R.drawable.soso_flag_ug
    "ca" -> R.drawable.soso_flag_ca
    "us" -> R.drawable.soso_flag_us
    "br" -> R.drawable.soso_flag_br
    "mx" -> R.drawable.soso_flag_mx
    "in" -> R.drawable.soso_flag_in
    "pk" -> R.drawable.soso_flag_pk
    else -> R.drawable.soso_scene_mer
}
