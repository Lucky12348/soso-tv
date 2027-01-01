package tv.own.owntv.soso.sort

import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/** The first level of "all bouquets". */
enum class Region { EUROPE, MAGHREB, MIDDLE_EAST, AFRICA, AMERICAS, ASIA, THEMES }

/**
 * A country as providers write it. [languages] are the languages of its channels, as ISO 639-1 codes.
 * [names] are the full names and codes that a category uses; [prefixes] are extra codes that only
 * channel and film names use.
 */
enum class Country(
    /** The flag to draw, and the country whose name to show unless the screen has its own. */
    val iso: String,
    val region: Region,
    val languages: Set<String>,
    val names: Set<String>,
    val prefixes: Set<String> = emptySet(),
) {
    FRANCE("fr", Region.EUROPE, setOf("fr"), setOf("FR", "FRANCE", "FRENCH"), setOf("FR-CAR", "FR-REU")),
    BELGIUM("be", Region.EUROPE, setOf("fr", "nl"), setOf("BE", "BELGIUM", "BELGIQUE")),
    SWITZERLAND("ch", Region.EUROPE, setOf("fr", "de", "it"), setOf("SWISS", "SWITZERLAND", "SUISSE")),
    SPAIN("es", Region.EUROPE, setOf("es"), setOf("ES", "SPAIN", "SPANISH"), setOf("ES TI")),
    PORTUGAL("pt", Region.EUROPE, setOf("pt"), setOf("PT", "PORTUGAL")),
    ITALY("it", Region.EUROPE, setOf("it"), setOf("IT", "ITALY")),
    GERMANY("de", Region.EUROPE, setOf("de"), setOf("DE", "GERMANY", "DEUTSCH"), setOf("GE")),
    AUSTRIA("at", Region.EUROPE, setOf("de"), setOf("AT", "AUSTRIA")),
    NETHERLANDS("nl", Region.EUROPE, setOf("nl"), setOf("NL", "NETHERLAND", "NETHERLANDS")),
    UNITED_KINGDOM("gb", Region.EUROPE, setOf("en"), setOf("UK", "UNITED KINGDOM"), setOf("EN", "EPL")),
    IRELAND("ie", Region.EUROPE, setOf("en"), setOf("IE", "IRELAND")),
    GREECE("gr", Region.EUROPE, setOf("el"), setOf("GR", "GREECE")),
    POLAND("pl", Region.EUROPE, setOf("pl"), setOf("PL", "POLAND", "POLISH")),
    ROMANIA("ro", Region.EUROPE, setOf("ro"), setOf("RO", "ROMANIA")),
    SWEDEN("se", Region.EUROPE, setOf("sv"), setOf("SE", "SWEDEN"), setOf("SW")),
    NORWAY("no", Region.EUROPE, setOf("no"), setOf("NO", "NORWAY")),
    DENMARK("dk", Region.EUROPE, setOf("da"), setOf("DK", "DENMARK")),
    FINLAND("fi", Region.EUROPE, setOf("fi"), setOf("FI", "FINLAND")),
    ICELAND("is", Region.EUROPE, setOf("is"), setOf("IS", "ICELAND")),
    ALBANIA("al", Region.EUROPE, setOf("sq"), setOf("ALB", "ALBANIA")),
    EX_YUGOSLAVIA("rs", Region.EUROPE, setOf("sr"), setOf("EXYU", "EX-YU")),
    BULGARIA("bg", Region.EUROPE, setOf("bg"), setOf("BG", "BULGARIA", "BULGARIAN")),
    HUNGARY("hu", Region.EUROPE, setOf("hu"), setOf("HU", "HUNGARIA", "HUNGARY")),
    RUSSIA("ru", Region.EUROPE, setOf("ru"), setOf("RU", "RUSSIA", "RUSSIAN")),
    UKRAINE("ua", Region.EUROPE, setOf("uk"), setOf("UKR", "UKRAIN", "UKRAINE")),
    TURKEY("tr", Region.EUROPE, setOf("tr"), setOf("TR", "TURKEY", "TURKISH")),

    MOROCCO("ma", Region.MAGHREB, setOf("ar"), setOf("MA", "MOROCCO", "MAROC")),
    ALGERIA("dz", Region.MAGHREB, setOf("ar"), setOf("DZ", "ALGERIA", "ALGERIE")),
    TUNISIA("tn", Region.MAGHREB, setOf("ar"), setOf("TN", "TUNISIA", "TUNISIE"), setOf("TUN")),
    LIBYA("ly", Region.MAGHREB, setOf("ar"), setOf("LY", "LIBYA", "LIBYE")),
    MAURITANIA("mr", Region.MAGHREB, setOf("ar"), setOf("MR", "MAURITANIA", "MAURITANIE")),

    EGYPT("eg", Region.MIDDLE_EAST, setOf("ar"), setOf("EG", "EGYPT", "EGYPTE")),
    SAUDI_ARABIA("sa", Region.MIDDLE_EAST, setOf("ar"), setOf("SAUDI", "SAUDI ARABIA"), setOf("SA")),
    EMIRATES("ae", Region.MIDDLE_EAST, setOf("ar"), setOf("AE", "UAE")),
    QATAR("qa", Region.MIDDLE_EAST, setOf("ar"), setOf("QA", "QATAR")),
    KUWAIT("kw", Region.MIDDLE_EAST, setOf("ar"), setOf("KW", "KUWAIT")),
    BAHRAIN("bh", Region.MIDDLE_EAST, setOf("ar"), setOf("BH", "BAHRAIN")),
    OMAN("om", Region.MIDDLE_EAST, setOf("ar"), setOf("OM", "OMAN")),
    YEMEN("ye", Region.MIDDLE_EAST, setOf("ar"), setOf("YE", "YEMEN")),
    LEBANON("lb", Region.MIDDLE_EAST, setOf("ar"), setOf("LB", "LEBANON", "LIBAN")),
    SYRIA("sy", Region.MIDDLE_EAST, setOf("ar"), setOf("SY", "SYRIA", "SYRYA", "SYRIE")),
    JORDAN("jo", Region.MIDDLE_EAST, setOf("ar"), setOf("JO", "JORDAN")),
    PALESTINE("ps", Region.MIDDLE_EAST, setOf("ar"), setOf("PS", "PALESTINE")),
    IRAQ("iq", Region.MIDDLE_EAST, setOf("ar"), setOf("IQ", "IRAQ", "IRAK")),
    SUDAN("sd", Region.MIDDLE_EAST, setOf("ar"), setOf("SD", "SUDAN", "SOUDAN")),
    IRAN("ir", Region.MIDDLE_EAST, setOf("fa"), setOf("IR", "IRAN", "PERSIAN")),
    KURDISTAN("iq", Region.MIDDLE_EAST, setOf("ku"), setOf("KU", "KURDISTAN", "KURDISH")),
    ISRAEL("il", Region.MIDDLE_EAST, setOf("he"), setOf("IL", "HEBREW", "ISRAEL")),

    SENEGAL("sn", Region.AFRICA, setOf("fr"), setOf("SN", "SENEGAL")),
    IVORY_COAST("ci", Region.AFRICA, setOf("fr"), setOf("CI", "COTEDIVOIRE", "COTE D'IVOIRE"), setOf("IC")),
    CAMEROON("cm", Region.AFRICA, setOf("fr", "en"), setOf("CM", "CAMEROON", "CAMEROUN")),
    MALI("ml", Region.AFRICA, setOf("fr"), setOf("ML", "MALI")),
    NIGERIA("ng", Region.AFRICA, setOf("en"), setOf("NG", "NIGERIA")),
    SOUTH_AFRICA("za", Region.AFRICA, setOf("en"), setOf("SAF", "SOUTH AFRICA")),
    SOMALIA("so", Region.AFRICA, setOf("so"), setOf("SOM", "SOMALIA", "SOMALI")),
    UGANDA("ug", Region.AFRICA, setOf("en"), setOf("UGANDA")),

    QUEBEC("ca", Region.AMERICAS, setOf("fr"), setOf("QUEBEC", "QUEBECOIS"), setOf("CAFR")),
    CANADA("ca", Region.AMERICAS, setOf("en"), setOf("CA", "CANADA")),
    UNITED_STATES("us", Region.AMERICAS, setOf("en"), setOf("US", "USA")),
    BRAZIL("br", Region.AMERICAS, setOf("pt"), setOf("BR", "BRAZIL")),
    MEXICO("mx", Region.AMERICAS, setOf("es"), setOf("MX", "MEXICO")),
    LATIN_AMERICA("mx", Region.AMERICAS, setOf("es"), setOf("LATINO"), setOf("LAT")),

    INDIA("in", Region.ASIA, setOf("hi"), setOf("IN", "INDIA", "INDIAN")),
    PAKISTAN("pk", Region.ASIA, setOf("ur"), setOf("PK", "PAKISTAN")),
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
