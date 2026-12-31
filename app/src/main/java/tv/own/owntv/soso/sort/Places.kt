package tv.own.owntv.soso.sort

/** The first level of "all bouquets". */
enum class Region { EUROPE, MAGHREB, MIDDLE_EAST, AFRICA, AMERICAS, ASIA, THEMES }

/**
 * A country as providers write it. [languages] are the languages of its channels, as ISO 639-1 codes.
 * [names] are the full names and codes that a category uses; [prefixes] are extra codes that only
 * channel and film names use.
 */
enum class Country(
    val region: Region,
    val languages: Set<String>,
    val names: Set<String>,
    val prefixes: Set<String> = emptySet(),
) {
    FRANCE(Region.EUROPE, setOf("fr"), setOf("FR", "FRANCE", "FRENCH"), setOf("FR-CAR", "FR-REU")),
    BELGIUM(Region.EUROPE, setOf("fr", "nl"), setOf("BE", "BELGIUM", "BELGIQUE")),
    SWITZERLAND(Region.EUROPE, setOf("fr", "de", "it"), setOf("SWISS", "SWITZERLAND", "SUISSE")),
    SPAIN(Region.EUROPE, setOf("es"), setOf("ES", "SPAIN", "SPANISH"), setOf("ES TI")),
    PORTUGAL(Region.EUROPE, setOf("pt"), setOf("PT", "PORTUGAL")),
    ITALY(Region.EUROPE, setOf("it"), setOf("IT", "ITALY")),
    GERMANY(Region.EUROPE, setOf("de"), setOf("DE", "GERMANY", "DEUTSCH"), setOf("GE")),
    AUSTRIA(Region.EUROPE, setOf("de"), setOf("AT", "AUSTRIA")),
    NETHERLANDS(Region.EUROPE, setOf("nl"), setOf("NL", "NETHERLAND", "NETHERLANDS")),
    UNITED_KINGDOM(Region.EUROPE, setOf("en"), setOf("UK", "UNITED KINGDOM"), setOf("EN", "EPL")),
    IRELAND(Region.EUROPE, setOf("en"), setOf("IE", "IRELAND")),
    GREECE(Region.EUROPE, setOf("el"), setOf("GR", "GREECE")),
    POLAND(Region.EUROPE, setOf("pl"), setOf("PL", "POLAND", "POLISH")),
    ROMANIA(Region.EUROPE, setOf("ro"), setOf("RO", "ROMANIA")),
    SWEDEN(Region.EUROPE, setOf("sv"), setOf("SE", "SWEDEN"), setOf("SW")),
    NORWAY(Region.EUROPE, setOf("no"), setOf("NO", "NORWAY")),
    DENMARK(Region.EUROPE, setOf("da"), setOf("DK", "DENMARK")),
    FINLAND(Region.EUROPE, setOf("fi"), setOf("FI", "FINLAND")),
    ICELAND(Region.EUROPE, setOf("is"), setOf("IS", "ICELAND")),
    ALBANIA(Region.EUROPE, setOf("sq"), setOf("ALB", "ALBANIA")),
    EX_YUGOSLAVIA(Region.EUROPE, setOf("sr"), setOf("EXYU", "EX-YU")),
    BULGARIA(Region.EUROPE, setOf("bg"), setOf("BG", "BULGARIA", "BULGARIAN")),
    HUNGARY(Region.EUROPE, setOf("hu"), setOf("HU", "HUNGARIA", "HUNGARY")),
    RUSSIA(Region.EUROPE, setOf("ru"), setOf("RU", "RUSSIA", "RUSSIAN")),
    UKRAINE(Region.EUROPE, setOf("uk"), setOf("UKR", "UKRAIN", "UKRAINE")),
    TURKEY(Region.EUROPE, setOf("tr"), setOf("TR", "TURKEY", "TURKISH")),

    MOROCCO(Region.MAGHREB, setOf("ar"), setOf("MA", "MOROCCO", "MAROC")),
    ALGERIA(Region.MAGHREB, setOf("ar"), setOf("DZ", "ALGERIA", "ALGERIE")),
    TUNISIA(Region.MAGHREB, setOf("ar"), setOf("TN", "TUNISIA", "TUNISIE"), setOf("TUN")),
    LIBYA(Region.MAGHREB, setOf("ar"), setOf("LY", "LIBYA", "LIBYE")),
    MAURITANIA(Region.MAGHREB, setOf("ar"), setOf("MR", "MAURITANIA", "MAURITANIE")),

    EGYPT(Region.MIDDLE_EAST, setOf("ar"), setOf("EG", "EGYPT", "EGYPTE")),
    SAUDI_ARABIA(Region.MIDDLE_EAST, setOf("ar"), setOf("SAUDI", "SAUDI ARABIA"), setOf("SA")),
    EMIRATES(Region.MIDDLE_EAST, setOf("ar"), setOf("AE", "UAE")),
    QATAR(Region.MIDDLE_EAST, setOf("ar"), setOf("QA", "QATAR")),
    KUWAIT(Region.MIDDLE_EAST, setOf("ar"), setOf("KW", "KUWAIT")),
    BAHRAIN(Region.MIDDLE_EAST, setOf("ar"), setOf("BH", "BAHRAIN")),
    OMAN(Region.MIDDLE_EAST, setOf("ar"), setOf("OM", "OMAN")),
    YEMEN(Region.MIDDLE_EAST, setOf("ar"), setOf("YE", "YEMEN")),
    LEBANON(Region.MIDDLE_EAST, setOf("ar"), setOf("LB", "LEBANON", "LIBAN")),
    SYRIA(Region.MIDDLE_EAST, setOf("ar"), setOf("SY", "SYRIA", "SYRYA", "SYRIE")),
    JORDAN(Region.MIDDLE_EAST, setOf("ar"), setOf("JO", "JORDAN")),
    PALESTINE(Region.MIDDLE_EAST, setOf("ar"), setOf("PS", "PALESTINE")),
    IRAQ(Region.MIDDLE_EAST, setOf("ar"), setOf("IQ", "IRAQ", "IRAK")),
    SUDAN(Region.MIDDLE_EAST, setOf("ar"), setOf("SD", "SUDAN", "SOUDAN")),
    IRAN(Region.MIDDLE_EAST, setOf("fa"), setOf("IR", "IRAN", "PERSIAN")),
    KURDISTAN(Region.MIDDLE_EAST, setOf("ku"), setOf("KU", "KURDISTAN", "KURDISH")),
    ISRAEL(Region.MIDDLE_EAST, setOf("he"), setOf("IL", "HEBREW", "ISRAEL")),

    SENEGAL(Region.AFRICA, setOf("fr"), setOf("SN", "SENEGAL")),
    IVORY_COAST(Region.AFRICA, setOf("fr"), setOf("CI", "COTEDIVOIRE", "COTE D'IVOIRE"), setOf("IC")),
    CAMEROON(Region.AFRICA, setOf("fr", "en"), setOf("CM", "CAMEROON", "CAMEROUN")),
    MALI(Region.AFRICA, setOf("fr"), setOf("ML", "MALI")),
    NIGERIA(Region.AFRICA, setOf("en"), setOf("NG", "NIGERIA")),
    SOUTH_AFRICA(Region.AFRICA, setOf("en"), setOf("SAF", "SOUTH AFRICA")),
    SOMALIA(Region.AFRICA, setOf("so"), setOf("SOM", "SOMALIA", "SOMALI")),
    UGANDA(Region.AFRICA, setOf("en"), setOf("UGANDA")),

    QUEBEC(Region.AMERICAS, setOf("fr"), setOf("QUEBEC", "QUEBECOIS"), setOf("CAFR")),
    CANADA(Region.AMERICAS, setOf("en"), setOf("CA", "CANADA")),
    UNITED_STATES(Region.AMERICAS, setOf("en"), setOf("US", "USA")),
    BRAZIL(Region.AMERICAS, setOf("pt"), setOf("BR", "BRAZIL")),
    MEXICO(Region.AMERICAS, setOf("es"), setOf("MX", "MEXICO")),
    LATIN_AMERICA(Region.AMERICAS, setOf("es"), setOf("LATINO"), setOf("LAT")),

    INDIA(Region.ASIA, setOf("hi"), setOf("IN", "INDIA", "INDIAN")),
    PAKISTAN(Region.ASIA, setOf("ur"), setOf("PK", "PAKISTAN")),
    ;

    companion object {
        private val byName = entries.flatMap { c -> c.names.map { it to c } }.toMap()
        private val byPrefix = byName + entries.flatMap { c -> c.prefixes.map { it to c } }.toMap()

        /** The country that [segment] names, or starts with ("BELGIUM DAZN PPV"). */
        fun ofSegment(segment: String): Country? {
            val text = segment.plain()
            byName[text]?.let { return it }
            // A two-letter code must stand alone: "IN ARENA" is not India.
            return byName.entries
                .filter { it.key.length > 3 && text.startsWith(it.key + " ") }
                .maxByOrNull { it.key.length }?.value
        }

        // "CH" is left out: it is Switzerland for channels but China for films.
        fun ofPrefix(prefix: String): Country? = byPrefix[prefix.plain()]
    }
}
