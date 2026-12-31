package tv.own.owntv.soso.sort

import java.text.Normalizer

private val MARKS = Regex("\\p{Mn}+")
private val SPACES = Regex("\\s+")

/** Upper case, no accents, single spaces: how names are compared. */
internal fun String.plain(): String =
    Normalizer.normalize(this, Normalizer.Form.NFKD).replace(MARKS, "").replace(SPACES, " ").trim().uppercase()
