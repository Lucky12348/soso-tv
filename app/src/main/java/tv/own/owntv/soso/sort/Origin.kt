package tv.own.owntv.soso.sort

/** Where films and series come from, as their source tells it. [id] is what the choice is remembered by. */
sealed interface Origin {
    val id: String

    data class From(val country: Country) : Origin { override val id get() = country.name }

    /** In Arabic, when the source does not say from which country. */
    data object ArabWorld : Origin { override val id get() = "ARAB" }

    /** Neither the category nor the title tells. */
    data object Elsewhere : Origin { override val id get() = "OTHER" }

    companion object {
        fun of(id: String?): Origin? = when (id) {
            null -> null
            ArabWorld.id -> ArabWorld
            Elsewhere.id -> Elsewhere
            else -> Country.entries.firstOrNull { it.name == id }?.let { From(it) }
        }

        /** What the title's own code says. */
        fun of(name: VodName): Origin = name.country?.let { From(it) } ?: if ("ar" in name.languages) ArabWorld else Elsewhere
    }
}
