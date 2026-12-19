package app.brumi.core.model

import java.util.Locale

/** The text with its first letter a capital, for a word or line that starts a sentence: "laadstop" → "Laadstop". */
fun String.capitalized(): String = replaceFirstChar { it.titlecase(DUTCH) }

private val DUTCH: Locale = Locale.forLanguageTag("nl-NL")
