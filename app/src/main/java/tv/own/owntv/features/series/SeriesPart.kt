package tv.own.owntv.features.series

import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.SeriesEntity

/** One of the listings that make up a series. [number] is the season that its name says it is. */
class SeriesPart(val show: SeriesEntity, val number: Int?)

/** Such a listing calls its only season the first, whichever it is. */
fun numbered(episodes: List<EpisodeEntity>, number: Int?): List<EpisodeEntity> =
    if (number == null || episodes.distinctBy { it.seasonNumber }.size != 1) episodes else episodes.map { it.copy(seasonNumber = number) }

/** The seasons of every listing together. One found twice is taken where it has the most episodes. */
fun joined(listings: List<List<EpisodeEntity>>): List<EpisodeEntity> =
    if (listings.size == 1) listings.single()
    else listings.flatMap { it.groupBy(EpisodeEntity::seasonNumber).toList() }.groupBy({ it.first }, { it.second }).flatMap { (_, same) -> same.maxBy { it.size } }
