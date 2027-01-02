package tv.own.owntv.soso.live

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import java.util.Locale
import tv.own.owntv.R
import tv.own.owntv.soso.sort.Bouquet
import tv.own.owntv.soso.sort.CategorySorter
import tv.own.owntv.soso.sort.Country
import tv.own.owntv.soso.sort.DirectPage
import tv.own.owntv.soso.sort.DirectRow
import tv.own.owntv.soso.sort.Pack
import tv.own.owntv.soso.sort.Quality
import tv.own.owntv.soso.sort.Region
import tv.own.owntv.soso.sort.Shelf
import tv.own.owntv.soso.sort.Theme
import tv.own.owntv.soso.ui.Disc
import tv.own.owntv.soso.ui.RowArt
import tv.own.owntv.soso.ui.grouped

@Composable
fun titleOf(page: DirectPage): String = when (page) {
    DirectPage.First -> stringResource(R.string.soso_home_direct)
    DirectPage.Everything -> stringResource(R.string.soso_direct_everything)
    is DirectPage.InRegion -> stringResource(nameOf(page.region))
    is DirectPage.InCountry -> nameOf(page.country)
    is DirectPage.InPack -> stringResource(nameOf(page.pack))
    is DirectPage.Channels -> when (val from = page.from) {
        Bouquet.Favorites -> stringResource(R.string.soso_direct_favorites)
        is Bouquet.OnShelf -> nameOf(from.shelf)
        is Bouquet.Whole -> nameOf(from.country)
        is Bouquet.Culture -> stringResource(R.string.soso_theme_culture)
        is Bouquet.Category -> from.name
        is Bouquet.Together -> stringResource(nameOf(from.pack))
    }
}

/** The name of [row] as listed on [page]. */
@Composable
fun titleOf(row: DirectRow, page: DirectPage): String =
    if (page is DirectPage.InCountry && row.opens == DirectPage.Channels(Bouquet.Whole(page.country))) {
        stringResource(R.string.soso_direct_whole_country)
    } else if (page is DirectPage.InPack && row.opens == DirectPage.Channels(Bouquet.Together(page.pack))) {
        stringResource(R.string.soso_direct_whole_country)
    } else {
        titleOf(row.opens)
    }

@Composable
fun subtitleOf(row: DirectRow): String? = when (row.opens) {
    DirectPage.Everything ->
        if (row.countries.isEmpty()) stringResource(R.string.soso_direct_everything_sub)
        else stringResource(R.string.soso_direct_everything_all, pluralStringResource(R.plurals.soso_countries, row.countries.size, row.countries.size), pluralStringResource(R.plurals.soso_bouquets, row.categories.size, row.categories.size))
    is DirectPage.InRegion -> {
        val names = row.countries.take(6).map { nameOf(it) }
        names.joinToString(", ").ifEmpty { null }
    }
    DirectPage.InPack(Pack.PREMIUM) -> stringResource(R.string.soso_direct_premium_sub)
    else -> null
}

/** What stands at the end of a line: its channels, or the bouquets it leads to. */
@Composable
fun amountOf(choice: DirectChoice): String = when (val page = choice.row.opens) {
    is DirectPage.Channels -> choice.count?.let { grouped(it) }.orEmpty()
    is DirectPage.InRegion -> (if (page.region == Region.THEMES || page.region == Region.ARAB_WORLD) pluralStringResource(R.plurals.soso_bouquets, choice.row.categories.size, choice.row.categories.size) else pluralStringResource(R.plurals.soso_countries, choice.row.countries.size, choice.row.countries.size)) + "  ›"
    is DirectPage.InCountry, is DirectPage.InPack -> pluralStringResource(R.plurals.soso_bouquets, choice.row.categories.size, choice.row.categories.size) + "  ›"
    else -> "›"
}

fun artOf(row: DirectRow): RowArt = when (val page = row.opens) {
    DirectPage.First, DirectPage.Everything -> RowArt.Theme(Disc.EVERYTHING)
    is DirectPage.InRegion -> if (page.region == Region.THEMES) RowArt.Theme(Disc.ENTERTAINMENT) else RowArt.Picture(pictureOf(page.region))
    is DirectPage.InCountry -> RowArt.Picture(flagOf(page.country))
    is DirectPage.InPack -> artOf(page.pack)
    is DirectPage.Channels -> when (val from = page.from) {
        Bouquet.Favorites -> RowArt.Theme(Disc.FAVORITES)
        is Bouquet.OnShelf -> artOf(from.shelf)
        is Bouquet.Whole -> RowArt.Picture(flagOf(from.country))
        is Bouquet.Culture -> RowArt.Theme(Disc.CULTURE)
        is Bouquet.Together -> artOf(from.pack)
        is Bouquet.Category -> RowArt.Theme(discOf(CategorySorter.live(from.name).theme))
    }
}

private fun artOf(pack: Pack): RowArt = when (pack) {
    Pack.PREMIUM -> RowArt.Words(listOf("ARABIC" to Color.White, "PREMIUM" to Color.White), Color(0xFF2E9E5B))
    Pack.MBC_SHAHID -> RowArt.Words(listOf("MBC" to Color(0xFFC4314B), "SHAHID" to Color(0xFF128C93)), Color.White)
    Pack.SPORT -> RowArt.Theme(Disc.SPORT)
}

/** The flag, with what the category is about in its corner. */
fun artOf(shelf: Shelf): RowArt {
    if (shelf == Shelf.CINEMA || shelf == Shelf.DOCUMENTARY) return RowArt.Theme(discOf(shelf.theme))
    val theme = shelf.theme.takeIf { it != Theme.GENERAL }
    return shelf.country?.let { RowArt.Picture(flagOf(it), theme?.let(::discOf)) } ?: RowArt.Theme(discOf(theme ?: Theme.GENERAL))
}

private fun discOf(theme: Theme): Disc = when (theme) {
    Theme.NEWS -> Disc.NEWS
    Theme.SPORT, Theme.EVENTS -> Disc.SPORT
    Theme.CINEMA -> Disc.CINEMA
    Theme.DOCUMENTARY -> Disc.DOCUMENTARY
    Theme.KIDS -> Disc.KIDS
    Theme.MUSIC -> Disc.MUSIC
    Theme.CULTURE -> Disc.CULTURE
    Theme.ENTERTAINMENT -> Disc.ENTERTAINMENT
    Theme.GENERAL, Theme.REGIONAL, Theme.OTHER -> Disc.GENERAL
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
}

@StringRes
fun nameOf(pack: Pack): Int = when (pack) {
    Pack.PREMIUM -> R.string.soso_pack_premium
    Pack.MBC_SHAHID -> R.string.soso_pack_mbc_shahid
    Pack.SPORT -> R.string.soso_pack_sport
}

@StringRes
fun nameOf(region: Region): Int = when (region) {
    Region.EUROPE -> R.string.soso_region_europe
    Region.ARAB_WORLD -> R.string.soso_region_arab
    Region.MIDDLE_EAST -> R.string.soso_region_middle_east
    Region.AFRICA -> R.string.soso_region_africa
    Region.AMERICAS -> R.string.soso_region_americas
    Region.ASIA -> R.string.soso_region_asia
    Region.THEMES -> R.string.soso_region_themes
}

@DrawableRes
private fun pictureOf(region: Region): Int = when (region) {
    Region.EUROPE -> R.drawable.soso_scene_montagne
    Region.ARAB_WORLD -> R.drawable.soso_scene_medina
    Region.MIDDLE_EAST -> R.drawable.soso_scene_desert
    Region.AFRICA -> R.drawable.soso_scene_mer
    Region.AMERICAS -> R.drawable.soso_scene_ville
    Region.ASIA -> R.drawable.soso_scene_lanternes
    Region.THEMES -> R.drawable.soso_scene_concert
}

@Composable
fun nameOf(country: Country): String = when (country) {
    Country.QUEBEC -> stringResource(R.string.soso_country_quebec)
    Country.EX_YUGOSLAVIA -> stringResource(R.string.soso_country_ex_yugoslavia)
    Country.KURDISTAN -> stringResource(R.string.soso_country_kurdistan)
    Country.NORDIC -> stringResource(R.string.soso_country_nordic)
    Country.CARIBBEAN -> stringResource(R.string.soso_country_caribbean)
    Country.AFRICA -> stringResource(R.string.soso_country_africa)
    Country.ASIA -> stringResource(R.string.soso_country_asia)
    Country.LATIN_AMERICA -> stringResource(R.string.soso_country_latin_america)
    // The system knows the other names; in the language of the app, like the rest of these screens.
    else -> Locale.Builder().setRegion(country.iso.uppercase(Locale.ROOT)).build()
        .getDisplayCountry(Locale.getDefault())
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
fun flagOf(country: Country): Int = when (country.iso) {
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
    "cy" -> R.drawable.soso_flag_cy
    "mt" -> R.drawable.soso_flag_mt
    "am" -> R.drawable.soso_flag_am
    "az" -> R.drawable.soso_flag_az
    "ee" -> R.drawable.soso_flag_ee
    "lv" -> R.drawable.soso_flag_lv
    "lt" -> R.drawable.soso_flag_lt
    "sk" -> R.drawable.soso_flag_sk
    "cz" -> R.drawable.soso_flag_cz
    "ge" -> R.drawable.soso_flag_ge
    "sv" -> R.drawable.soso_flag_sv
    "au" -> R.drawable.soso_flag_au
    "nz" -> R.drawable.soso_flag_nz
    "kz" -> R.drawable.soso_flag_kz
    "id" -> R.drawable.soso_flag_id
    "th" -> R.drawable.soso_flag_th
    "my" -> R.drawable.soso_flag_my
    "ph" -> R.drawable.soso_flag_ph
    "vn" -> R.drawable.soso_flag_vn
    "sg" -> R.drawable.soso_flag_sg
    "kh" -> R.drawable.soso_flag_kh
    "cn" -> R.drawable.soso_flag_cn
    "jp" -> R.drawable.soso_flag_jp
    "kr" -> R.drawable.soso_flag_kr
    "af" -> R.drawable.soso_flag_af
    "bd" -> R.drawable.soso_flag_bd
    else -> R.drawable.soso_scene_mer
}
