package fr.blockwork.python

import fr.blockwork.i18n.tr
import kotlin.math.floor
import kotlin.math.pow

/** Suite de valeurs : liste modifiable, ou n-uplet quand la valeur est `PyValue.Tuple`. */
internal class PySequence(items: List<PyValue>) {
    private val storage: ArrayList<PyValue>
    val items: List<PyValue> get() = storage
    /** Niveau d'imbrication, borné pour que rien ne déborde la pile. */
    private var depth: Int

    init {
        if (items.size > MAXIMUM_COUNT) fail(tr("la liste est trop longue.", "the list is too long."))
        storage = ArrayList(items)
        depth = 1 + (items.maxOfOrNull(::depthOf) ?: 0)
        check()
    }

    private fun check() {
        if (storage.size > MAXIMUM_COUNT) fail(tr("la liste est trop longue.", "the list is too long."))
        if (depth > MAXIMUM_DEPTH) fail(tr("trop de listes les unes dans les autres.", "too many lists inside each other."))
    }

    operator fun set(index: Int, value: PyValue) {
        storage[index] = value
        depth = maxOf(depth, 1 + depthOf(value))
        check()
    }

    fun insert(index: Int, value: PyValue) {
        storage.add(index, value)
        depth = maxOf(depth, 1 + depthOf(value))
        check()
    }

    fun removeAt(index: Int) = storage.removeAt(index)

    fun replaceAll(values: List<PyValue>) {
        val copy = values.toList()
        storage.clear()
        storage.addAll(copy)
    }

    companion object {
        const val MAXIMUM_COUNT = 100_000
        private const val MAXIMUM_DEPTH = 100
        private fun depthOf(value: PyValue) = when (value) {
            is PyValue.PyList -> value.sequence.depth
            is PyValue.Tuple -> value.sequence.depth
            else -> 0
        }
    }
}

internal data class PyRange(val start: Long, val stop: Long, val step: Long) {
    val count: Long = run {
        val distance = if (step > 0) stop.toDouble() - start else start.toDouble() - stop
        if (distance <= 0) 0 else kotlin.math.ceil(distance / kotlin.math.abs(step.toDouble())).coerceAtMost(1e18).toLong()
    }

    /** `index` doit être inférieur à `count`. */
    fun at(index: Long) = start + index * step

    operator fun contains(value: Long): Boolean {
        if (!(if (step > 0) value in start until stop else value <= start && value > stop)) return false
        return runCatching { Math.subtractExact(value, start) }.getOrNull()?.let { it % step == 0L } ?: false
    }
}

internal sealed interface PyValue {
    data object None : PyValue
    data class Bool(val value: Boolean) : PyValue
    data class Integer(val value: Long) : PyValue
    data class Decimal(val value: Double) : PyValue
    data class Text(val value: String) : PyValue
    class PyList(val sequence: PySequence) : PyValue
    class Tuple(val sequence: PySequence) : PyValue
    class Range(val range: PyRange) : PyValue
    class Function(val definition: FunctionDefinition) : PyValue
    class Builtin(val name: String) : PyValue
    data object Robot : PyValue
    class Method(val receiver: PyValue, val name: String) : PyValue

    val typeName get() = when (this) {
        None -> tr("rien (None)", "nothing (None)")
        is Bool -> tr("vrai/faux", "true/false")
        is Integer, is Decimal -> tr("un nombre", "a number")
        is Text -> tr("un texte", "a text")
        is PyList -> tr("une liste", "a list")
        is Tuple -> tr("un groupe de valeurs", "a group of values")
        is Range -> tr("un range", "a range")
        is Function, is Builtin, is Method -> tr("une fonction", "a function")
        Robot -> tr("le robot", "the robot")
    }

    val isTrue get() = when (this) {
        None -> false
        is Bool -> value
        is Integer -> value != 0L
        is Decimal -> value != 0.0
        is Text -> value.isNotEmpty()
        is PyList -> sequence.items.isNotEmpty()
        is Tuple -> sequence.items.isNotEmpty()
        is Range -> range.count > 0
        is Function, is Builtin, is Method, Robot -> true
    }

    /** Vaut aussi pour vrai (1) et faux (0), comme en Python. */
    val integer: Long? get() = when (this) {
        is Integer -> value
        is Bool -> if (value) 1 else 0
        else -> null
    }

    val number: Double? get() = if (this is Decimal) value else integer?.toDouble()

    /** Texte affiché par `print`. */
    val text get() = if (this is Text) value else representation(0)

    /** Texte tel qu'il s'écrirait dans le code. */
    private fun representation(depth: Int): String = when (this) {
        None -> "None"
        is Bool -> if (value) "True" else "False"
        is Integer -> value.toString()
        is Decimal -> decimalText(value)
        is Text -> "'" + value.replace("\n", "\\n") + "'"
        is PyList -> "[" + join(sequence.items, depth) + "]"
        is Tuple -> "(" + join(sequence.items, depth) + if (sequence.items.size == 1) ",)" else ")"
        is Range -> if (range.step == 1L) "range(${range.start}, ${range.stop})" else "range(${range.start}, ${range.stop}, ${range.step})"
        is Function -> tr("<fonction ${definition.name}>", "<function ${definition.name}>")
        is Builtin -> tr("<fonction $name>", "<function $name>")
        is Method -> tr("<fonction $name>", "<function $name>")
        Robot -> "<robot>"
    }

    companion object {
        const val MAXIMUM_TEXT = 1_000_000

        /** Une liste peut se contenir elle-même : on s'arrête après quelques niveaux. */
        private fun join(items: List<PyValue>, depth: Int): String {
            if (depth >= 6) return "…"
            val parts = items.take(1000).map { it.representation(depth + 1) }
            return (if (items.size > 1000) parts + "…" else parts).joinToString(", ")
        }

        /** Écriture de Python : 100000.0 et 1e+16, là où la machine virtuelle écrirait 1.0E16. */
        private fun decimalText(value: Double): String {
            if (value == 0.0) return if (1 / value < 0) "-0.0" else "0.0"
            // Le plus petit nombre de chiffres qui redonne la même valeur (les anciens Android en écrivent parfois trop).
            val digits = (1..17).firstNotNullOf { count ->
                "%.${count - 1}e".format(java.util.Locale.ROOT, value).takeIf { it.toDouble() == value || count == 17 }
            }
            val (mantissa, exponentText) = digits.split("e")
            val exponent = exponentText.toInt()
            if (exponent in -4..15) {
                val plain = java.math.BigDecimal(digits).toPlainString()
                return if ('.' in plain) plain else "$plain.0"
            }
            val sign = if (exponent < 0) "-" else "+"
            return "${mantissa}e$sign%02d".format(java.util.Locale.ROOT, kotlin.math.abs(exponent))
        }

        fun areEqual(a: PyValue, b: PyValue, depth: Int = 0): Boolean {
            fun same(x: PySequence, y: PySequence) = x === y || (depth < 20 && x.items.size == y.items.size &&
                x.items.indices.all { areEqual(x.items[it], y.items[it], depth + 1) })
            val x = a.integer
            val y = b.integer
            if (x != null && y != null) return x == y
            val p = a.number
            val q = b.number
            if (p != null && q != null) return p == q
            return when {
                a is PyList && b is PyList -> same(a.sequence, b.sequence)
                a is Tuple && b is Tuple -> same(a.sequence, b.sequence)
                a is Range && b is Range -> a.range == b.range
                a is Function && b is Function -> a.definition === b.definition
                a is Text && b is Text -> a.value == b.value
                else -> (a == None && b == None) || (a == Robot && b == Robot)
            }
        }

        /** Compare deux nombres ou deux textes. */
        fun isLess(a: PyValue, b: PyValue): Boolean {
            val x = a.integer
            val y = b.integer
            if (x != null && y != null) return x < y
            val p = a.number
            val q = b.number
            if (p != null && q != null) return p < q
            if (a is Text && b is Text) return a.value < b.value
            fail(tr("on ne peut pas comparer ${a.typeName} avec ${b.typeName}.", "you can't compare ${a.typeName} with ${b.typeName}."))
        }
    }
}

internal object Arithmetic {
    private fun tooBig(): Nothing = fail(tr("le nombre est trop grand.", "the number is too big."))
    private inline fun checked(body: () -> Long): PyValue =
        PyValue.Integer(try { body() } catch (_: ArithmeticException) { tooBig() })

    fun negate(value: PyValue): PyValue {
        value.integer?.let { return checked { Math.negateExact(it) } }
        value.number?.let { return PyValue.Decimal(-it) }
        fail(tr("« - » ne marche pas avec ${value.typeName}.", "“-” does not work with ${value.typeName}."))
    }

    fun apply(op: String, a: PyValue, b: PyValue): PyValue {
        val x = a.integer
        val y = b.integer
        if (x != null && y != null) return integers(op, x, y)
        val p = a.number
        val q = b.number
        if (p != null && q != null) return decimals(op, p, q)
        val times = x ?: y
        when {
            op == "+" && a is PyValue.Text && b is PyValue.Text -> {
                if (a.value.length + b.value.length > PyValue.MAXIMUM_TEXT) fail(tr("le texte est trop long.", "the text is too long."))
                return PyValue.Text(a.value + b.value)
            }
            op == "+" && a is PyValue.PyList && b is PyValue.PyList ->
                return PyValue.PyList(PySequence(a.sequence.items + b.sequence.items))
            op == "*" && times != null && (a is PyValue.Text || b is PyValue.Text) -> {
                val text = (a as? PyValue.Text ?: b as PyValue.Text).value
                if (times > 0 && text.length > PyValue.MAXIMUM_TEXT / times) fail(tr("le texte est trop long.", "the text is too long."))
                return PyValue.Text(if (text.isEmpty()) "" else text.repeat(times.coerceAtLeast(0).toInt()))
            }
            op == "*" && times != null && (a is PyValue.PyList || b is PyValue.PyList) -> {
                val items = (a as? PyValue.PyList ?: b as PyValue.PyList).sequence.items
                if (times > 0 && items.size > PySequence.MAXIMUM_COUNT / times) fail(tr("la liste est trop longue.", "the list is too long."))
                val count = if (items.isEmpty()) 0 else times.coerceAtLeast(0).toInt()
                return PyValue.PyList(PySequence(List(items.size * count) { items[it % items.size] }))
            }
            op == "+" && (a is PyValue.Text || b is PyValue.Text) ->
                fail(tr("pour coller un texte et ${(if (a is PyValue.Text) b else a).typeName}, utilise str(…) ou f\"…\".", "to join a text and ${(if (a is PyValue.Text) b else a).typeName}, use str(…) or f\"…\"."))
        }
        fail(tr("« $op » ne marche pas entre ${a.typeName} et ${b.typeName}.", "“$op” does not work between ${a.typeName} and ${b.typeName}."))
    }

    private fun integers(op: String, x: Long, y: Long): PyValue = when {
        op == "+" -> checked { Math.addExact(x, y) }
        op == "-" -> checked { Math.subtractExact(x, y) }
        op == "*" -> checked { Math.multiplyExact(x, y) }
        op == "//" || op == "%" -> {
            if (y == 0L) fail(tr("on ne peut pas diviser par zéro.", "you can't divide by zero."))
            if (op == "%") PyValue.Integer(Math.floorMod(x, y))
            else if (y == -1L) negate(PyValue.Integer(x))
            else PyValue.Integer(Math.floorDiv(x, y))
        }
        op == "**" && y >= 0 -> checked {
            var result = 1L
            var base = x
            var exponent = y
            while (exponent > 0) {
                if (exponent and 1L == 1L) result = Math.multiplyExact(result, base)
                exponent = exponent shr 1
                if (exponent > 0) base = Math.multiplyExact(base, base)
            }
            result
        }
        else -> decimals(op, x.toDouble(), y.toDouble())
    }

    private fun decimals(op: String, x: Double, y: Double): PyValue {
        if (op in setOf("/", "//", "%") && y == 0.0) fail(tr("on ne peut pas diviser par zéro.", "you can't divide by zero."))
        val result = when (op) {
            "+" -> x + y
            "-" -> x - y
            "*" -> x * y
            "/" -> x / y
            "//" -> floor(x / y)
            "%" -> x - floor(x / y) * y
            "**" -> x.pow(y)
            else -> fail(tr("« $op » n'est pas reconnu.", "“$op” is not recognized."))
        }
        return if (result.isFinite()) PyValue.Decimal(result) else tooBig()
    }

    fun compare(op: String, a: PyValue, b: PyValue): Boolean = when (op) {
        "==" -> PyValue.areEqual(a, b)
        "!=" -> !PyValue.areEqual(a, b)
        "<" -> PyValue.isLess(a, b)
        ">" -> PyValue.isLess(b, a)
        "<=" -> PyValue.isLess(a, b) || PyValue.areEqual(a, b)
        ">=" -> PyValue.isLess(b, a) || PyValue.areEqual(a, b)
        "in" -> contains(b, a)
        "not in" -> !contains(b, a)
        else -> fail(tr("« $op » n'est pas reconnu.", "“$op” is not recognized."))
    }

    private fun contains(container: PyValue, value: PyValue): Boolean = when (container) {
        is PyValue.PyList -> container.sequence.items.any { PyValue.areEqual(it, value) }
        is PyValue.Tuple -> container.sequence.items.any { PyValue.areEqual(it, value) }
        is PyValue.Range -> value.integer?.let { it in container.range } ?: false
        is PyValue.Text -> (value as? PyValue.Text ?: fail(tr("cherche un texte dans un texte.", "look for a text inside a text."))).value in container.value
        else -> fail(tr("« in » ne marche pas avec ${container.typeName}.", "“in” does not work with ${container.typeName}."))
    }
}
