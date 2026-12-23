package fr.blockwork.python

import fr.blockwork.i18n.tr
import java.text.Normalizer

/** Erreur de lecture ou d'exécution, avec un message pour débutants. `line` part de 1, null si inconnue. */
class PythonException(val text: String, var line: Int? = null) : Exception(text) {
    override val message get() = line?.let { tr("Ligne $it : $text", "Line $it: $text") } ?: text
}

internal fun fail(text: String, line: Int? = null): Nothing = throw PythonException(text, line)

internal object Suggestion {
    private val accents = Regex("\\p{M}+")

    /** Texte en minuscules, sans accent. */
    fun fold(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(accents, "").lowercase()

    /** « Tu voulais dire … ? » si un nom connu ressemble, sinon une chaîne vide. */
    fun hint(word: String, candidates: Collection<String>): String {
        val target = fold(word)
        val limit = if (target.length <= 3) 1 else 2
        val best = candidates.map { it to distance(target, fold(it)) }
            .minWithOrNull(compareBy({ it.second }, { it.first })) ?: return ""
        return if (best.second <= limit) tr(" Tu voulais dire « ${best.first} » ?", " Did you mean “${best.first}”?") else ""
    }

    /** Distance d'édition entre deux mots. */
    private fun distance(a: String, b: String): Int {
        val row = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            var diagonal = row[0]
            row[0] = i + 1
            for (j in b.indices) {
                val above = row[j + 1]
                row[j + 1] = minOf(above + 1, row[j] + 1, diagonal + if (a[i] == b[j]) 0 else 1)
                diagonal = above
            }
        }
        return row[b.length]
    }
}
