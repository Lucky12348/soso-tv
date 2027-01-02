package tv.own.owntv.soso

import org.json.JSONArray
import org.json.JSONException
import tv.own.owntv.soso.sort.VodGroup
import tv.own.owntv.soso.sort.titleKey

/** A listing, known by its title and its languages: its number can change when the source is read again. */
data class Listing(val title: String, val languages: Set<String>) {
    fun same(other: Listing) = title.titleKey() == other.title.titleKey() && languages == other.languages

    companion object {
        fun of(group: VodGroup) = group.versions.first().name.let { Listing(it.title, it.languages) }
    }
}

/** Listings that the app could not tell were the same series, as an Arabic title and its Turkish one. */
data class Together(val sets: List<List<Listing>> = emptyList()) {
    /** Those gathered with [one], without it. */
    fun with(one: Listing): List<Listing> = sets.firstOrNull { set -> set.any(one::same) }?.filterNot(one::same).orEmpty()

    /** The other titles of the series called [title], whatever the language. */
    fun titlesOf(title: String): List<String> = title.titleKey().let { key ->
        sets.filter { set -> set.any { it.title.titleKey() == key } }.flatten().map { it.title }.filter { it.titleKey() != key }.distinct()
    }

    fun joined(a: Listing, b: Listing): Together {
        if (a.same(b)) return this
        val (theirs, others) = sets.partition { set -> set.any { it.same(a) || it.same(b) } }
        val all = (theirs.flatten() + a + b).fold(emptyList<Listing>()) { kept, one -> if (kept.any(one::same)) kept else kept + one }
        return Together(others + listOf(all))
    }

    fun without(one: Listing): Together = Together(sets.map { set -> set.filterNot(one::same) }.filter { it.size > 1 })

    fun write(): String = JSONArray(sets.map { set -> JSONArray(set.map { JSONArray(listOf(it.title) + it.languages) }) }).toString()

    companion object {
        fun read(kept: String?): Together {
            if (kept == null) return Together()
            fun JSONArray.arrays() = (0 until length()).mapNotNull { optJSONArray(it) }
            return try {
                Together(JSONArray(kept).arrays().map { set -> set.arrays().map { one -> Listing(one.getString(0), (1 until one.length()).map(one::getString).toSet()) } })
            } catch (_: JSONException) {
                Together()
            }
        }
    }
}
