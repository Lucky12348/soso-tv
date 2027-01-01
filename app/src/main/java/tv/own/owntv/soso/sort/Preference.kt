package tv.own.owntv.soso.sort

import kotlinx.coroutines.flow.first

/** The best quality to choose without being asked. The better ones stay within reach, by hand. */
enum class TopQuality { AUTO, FHD, HD }

private fun TopQuality.above(quality: Quality): Int = when (this) {
    TopQuality.AUTO -> 0
    TopQuality.FHD -> if (quality == Quality.UHD || quality == Quality.EIGHT_K) 1 else 0
    TopQuality.HD -> when (quality) {
        Quality.EIGHT_K, Quality.UHD -> 2
        Quality.FHD -> 1
        else -> 0
    }
}

/** The versions too good for [top] go last: a channel that has no other still plays. */
fun <T> ChannelGroup<T>.upTo(top: TopQuality): ChannelGroup<T> =
    if (versions.all { top.above(it.name.quality) == 0 }) this else copy(versions = versions.sortedBy { top.above(it.name.quality) })

/** Never trades the language or the sound for a lighter picture. */
fun VodGroup.upTo(top: TopQuality): VodGroup {
    val best = versions.first()
    if (top == TopQuality.AUTO || !best.name.uhd) return this
    val lighter = versions.firstOrNull {
        !it.name.uhd && it.name.camera == best.name.camera && it.name.subtitled == best.name.subtitled && it.name.languages == best.name.languages
    } ?: return this
    return VodGroup(key, title, poster, listOf(lighter) + (versions - lighter), shelves, recent, season)
}
