package fr.blockwork.python

import fr.blockwork.i18n.tr
import kotlin.random.Random

/** Caractères d'un texte, sans couper les emojis en deux. */
internal fun String.characters(): List<PyValue> {
    val result = ArrayList<PyValue>(length)
    var index = 0
    while (index < length) {
        val size = Character.charCount(codePointAt(index))
        result += PyValue.Text(substring(index, index + size))
        index += size
    }
    return result
}

/** Contenu d'une valeur qu'on peut parcourir. */
internal fun itemsOf(value: PyValue): List<PyValue> = when (value) {
    is PyValue.PyList -> value.sequence.items
    is PyValue.Tuple -> value.sequence.items
    is PyValue.Text -> value.value.characters()
    is PyValue.Range -> {
        if (value.range.count > PySequence.MAXIMUM_COUNT) fail(tr("la liste est trop longue.", "the list is too long."))
        List(value.range.count.toInt()) { PyValue.Integer(value.range.at(it.toLong())) }
    }
    else -> fail(tr("il faut une liste, pas ${value.typeName}.", "this needs a list, not ${value.typeName}."))
}

/** Tri stable avec les erreurs de comparaison de Python. */
private fun sorted(items: List<PyValue>) =
    items.sortedWith { a, b -> if (PyValue.isLess(a, b)) -1 else if (PyValue.isLess(b, a)) 1 else 0 }

internal object Builtins {
    fun call(name: String, arguments: List<PyValue>): PyValue {
        fun one() = arguments.singleOrNull() ?: fail(tr("« $name » attend une seule valeur.", "“$name” needs exactly one value."))
        fun integer(value: PyValue) = value.integer ?: fail(tr("« $name » attend des nombres entiers, pas ${value.typeName}.", "“$name” needs whole numbers, not ${value.typeName}."))
        return when (name) {
            "range" -> {
                if (arguments.size !in 1..3) fail(tr("« range » attend 1, 2 ou 3 nombres.", "“range” needs 1, 2 or 3 numbers."))
                val numbers = arguments.map(::integer)
                if (numbers.size == 3 && numbers[2] == 0L) fail(tr("le pas de « range » ne peut pas être 0.", "the step of “range” can't be 0."))
                PyValue.Range(if (numbers.size == 1) PyRange(0, numbers[0], 1) else PyRange(numbers[0], numbers[1], numbers.getOrElse(2) { 1 }))
            }
            "len" -> {
                val value = one()
                if (value.number != null) fail(tr("un nombre n'a pas de longueur.", "a number has no length."))
                PyValue.Integer(if (value is PyValue.Range) value.range.count else itemsOf(value).size.toLong())
            }
            "str" -> PyValue.Text(one().text)
            "bool" -> PyValue.Bool(one().isTrue)
            "int" -> {
                val value = one()
                PyValue.Integer(if (value is PyValue.Text) value.value.trim().toLongOrNull() ?: fail(tr("« ${value.value} » n'est pas un nombre entier.", "“${value.value}” is not a whole number."))
                else whole(value) { if (it < 0) kotlin.math.ceil(it) else kotlin.math.floor(it) })
            }
            "float" -> {
                val value = one()
                PyValue.Decimal(if (value is PyValue.Text) value.value.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
                    ?: fail(tr("« ${value.value} » n'est pas un nombre.", "“${value.value}” is not a number.")) else number(value))
            }
            "abs" -> one().let { if (number(it) < 0) Arithmetic.negate(it) else it }
            "round" -> {
                if (arguments.size !in 1..2) fail(tr("« round » attend 1 ou 2 nombres.", "“round” needs 1 or 2 numbers."))
                if (arguments.size == 1) return PyValue.Integer(whole(arguments[0], Math::rint))
                val digits = integer(arguments[1])
                if (digits !in 0..10) fail(tr("choisis entre 0 et 10 décimales.", "choose between 0 and 10 decimals."))
                var scale = 1.0
                repeat(digits.toInt()) { scale *= 10 }
                val value = number(arguments[0])
                PyValue.Decimal((Math.rint(value * scale) / scale).takeIf { it.isFinite() } ?: value)
            }
            "min", "max" -> {
                val values = if (arguments.size == 1) itemsOf(arguments[0]) else arguments
                if (values.isEmpty()) fail(tr("« $name » a besoin d'au moins une valeur.", "“$name” needs at least one value."))
                values.reduce { best, value ->
                    if (if (name == "min") PyValue.isLess(value, best) else PyValue.isLess(best, value)) value else best
                }
            }
            "sum" -> itemsOf(one()).fold(PyValue.Integer(0) as PyValue) { total, value -> Arithmetic.apply("+", total, value) }
            "list" -> PyValue.PyList(PySequence(if (arguments.isEmpty()) emptyList() else itemsOf(one())))
            "sorted" -> PyValue.PyList(PySequence(sorted(itemsOf(one()))))
            "hasard", "random" -> {
                if (arguments.size != 2) fail(tr("« hasard » attend 2 nombres. Exemple : hasard(1, 6)", "“random” needs 2 numbers. Example: random(1, 6)"))
                val (a, b) = arguments.map(::integer)
                val low = minOf(a, b)
                val high = maxOf(a, b)
                PyValue.Integer(if (high < Long.MAX_VALUE) Random.nextLong(low, high + 1) else Random.nextLong(low, high))
            }
            else -> fail(tr("je ne connais pas « $name ».", "I don't know “$name”."))
        }
    }

    private fun number(value: PyValue) = value.number ?: fail(tr("il faut un nombre, pas ${value.typeName}.", "this needs a number, not ${value.typeName}."))

    private fun whole(value: PyValue, round: (Double) -> Double): Long {
        value.integer?.let { return it }
        val result = round(number(value))
        if (!(kotlin.math.abs(result) < 9.2e18)) fail(tr("le nombre est trop grand.", "the number is too big."))
        return result.toLong()
    }
}

/** Fonctions des listes et des textes. */
internal object Methods {
    fun call(name: String, value: PyValue, arguments: List<PyValue>): PyValue {
        fun expect(counts: IntRange) {
            if (arguments.size in counts) return
            val expected = if (counts.first == counts.last) "${counts.first}" else tr("${counts.first} ou ${counts.last}", "${counts.first} or ${counts.last}")
            fail(tr("« $name » attend $expected valeur${if (counts.last > 1) "s" else ""}, et tu en donnes ${arguments.size}.",
                "“$name” needs $expected value${if (counts.last == 1) "" else "s"}, and you give ${arguments.size}."))
        }
        fun position(argument: PyValue) = argument.integer ?: fail(tr("le numéro de case doit être un nombre entier.", "the position must be a whole number."))
        if (value is PyValue.PyList) {
            val list = value.sequence
            val count = list.items.size
            when (name) {
                "append" -> { expect(1..1); list.insert(count, arguments[0]) }
                "insert" -> {
                    expect(2..2)
                    val index = position(arguments[0])
                    list.insert((if (index < 0) maxOf(0, count + maxOf(index, -count.toLong())) else minOf(index, count.toLong())).toInt(), arguments[1])
                }
                "pop" -> {
                    expect(0..1)
                    if (count == 0) fail(tr("la liste est vide.", "the list is empty."))
                    val index = if (arguments.isEmpty()) count - 1L else arguments[0].integer
                    if (index == null || index < -count || index >= count) fail(tr("cette case n'existe pas dans la liste.", "this position is not in the list."))
                    return list.removeAt((if (index < 0) index + count else index).toInt())
                }
                "remove", "index" -> {
                    expect(1..1)
                    val index = list.items.indexOfFirst { PyValue.areEqual(it, arguments[0]) }
                    if (index < 0) fail(tr("« ${arguments[0].text} » n'est pas dans la liste.", "“${arguments[0].text}” is not in the list."))
                    if (name == "index") return PyValue.Integer(index.toLong())
                    list.removeAt(index)
                }
                "count" -> {
                    expect(1..1)
                    return PyValue.Integer(list.items.count { PyValue.areEqual(it, arguments[0]) }.toLong())
                }
                "reverse" -> { expect(0..0); list.replaceAll(list.items.reversed()) }
                "sort" -> { expect(0..0); list.replaceAll(sorted(list.items)) }
            }
            return PyValue.None
        }
        val text = (value as? PyValue.Text)?.value ?: fail(tr("« $name » n'existe pas pour ${value.typeName}.", "“$name” does not exist for ${value.typeName}."))
        return when (name) {
            "upper" -> { expect(0..0); PyValue.Text(text.uppercase()) }
            "lower" -> { expect(0..0); PyValue.Text(text.lowercase()) }
            "replace" -> {
                expect(2..2)
                val old = (arguments[0] as? PyValue.Text)?.value
                val new = (arguments[1] as? PyValue.Text)?.value
                if (old.isNullOrEmpty() || new == null) fail(tr("« replace » attend deux textes.", "“replace” needs two texts."))
                // Vérifié avant de remplacer : le résultat pourrait dépasser la mémoire.
                val count = text.windowedCount(old)
                if (text.length + count * (new.length - old.length) > PyValue.MAXIMUM_TEXT) fail(tr("le texte est trop long.", "the text is too long."))
                PyValue.Text(text.replace(old, new))
            }
            else -> {
                expect(0..1)
                val parts = if (arguments.isEmpty()) text.split(Regex("\\s+")).filter { it.isNotEmpty() } else {
                    val separator = (arguments[0] as? PyValue.Text)?.value
                    if (separator.isNullOrEmpty()) fail(tr("« split » attend un texte.", "“split” needs a text."))
                    text.split(separator)
                }
                PyValue.PyList(PySequence(parts.map { PyValue.Text(it) }))
            }
        }
    }

    private fun String.windowedCount(part: String): Long {
        var count = 0L
        var index = indexOf(part)
        while (index >= 0) {
            count++
            index = indexOf(part, index + part.length)
        }
        return count
    }
}
