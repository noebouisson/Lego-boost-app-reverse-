package fr.blockwork.i18n

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.properties.ReadOnlyProperty

/** Langue de l'app. Chaque texte est écrit dans les deux langues, à l'endroit où il sert. */
enum class AppLanguage(
    val code: String,
    /** Nom de la langue, dans cette langue. */
    val title: String,
) {
    FRENCH("fr", "Français"), ENGLISH("en", "English");

    val locale: Locale get() = Locale.forLanguageTag(code)

    companion object {
        /** Langue en cours, lisible depuis n'importe quel fil d'exécution. */
        @Volatile var current = FRENCH

        fun of(code: String?) = entries.firstOrNull { it.code == code }

        /** Français si l'appareil est en français, sinon anglais. */
        fun matching(device: Locale) = if (device.language == "fr") FRENCH else ENGLISH
    }
}

/** Texte dans la langue en cours. */
fun tr(french: String, english: String) = if (AppLanguage.current == AppLanguage.FRENCH) french else english

/** « 1 bloc », « 2 blocs ». En anglais, zéro prend aussi un « s ». */
fun plural(count: Int, word: String): String {
    val isPlural = if (AppLanguage.current == AppLanguage.FRENCH) count > 1 else count != 1
    return "$count $word${if (isPlural) "s" else ""}"
}

/** Valeur construite une seule fois par langue : catalogues de blocs, de niveaux… */
fun <T : Any> perLanguage(build: () -> T): ReadOnlyProperty<Any?, T> {
    val built = ConcurrentHashMap<AppLanguage, T>()
    return ReadOnlyProperty { _, _ ->
        val language = AppLanguage.current
        built[language] ?: build().also {
            // Si la langue a changé pendant la construction, les textes peuvent être mélangés : on ne garde rien.
            if (AppLanguage.current == language) built[language] = it
        }
    }
}
