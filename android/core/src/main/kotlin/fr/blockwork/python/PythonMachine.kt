package fr.blockwork.python

import fr.blockwork.blocks.RobotDevice
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** Exécute un programme en parcourant son arbre. Utilisée par une seule coroutine à la fois. */
internal class PythonMachine(
    device: RobotDevice,
    private val onPrint: (String) -> Unit,
    /** Appelé avec la ligne en cours, juste avant une action qui prend du temps. */
    private val onWait: (Int) -> Unit,
) {
    /** Façon dont une instruction se termine ; null : normalement. */
    private sealed interface Flow {
        data object Break : Flow
        data object Continue : Flow
        class Returned(val value: PyValue) : Flow
    }

    /** Variables d'une fonction en cours, ou du programme si `definition` est null. */
    private class Scope(val definition: FunctionDefinition?) {
        val values = HashMap<String, PyValue>()
        fun owns(name: String) = definition != null && name in definition.locals
    }

    private val robot = RobotCommands(device)
    private val globals = Scope(null)
    private var calls = 0
    private var sliceStart = System.nanoTime()
    var line = 0
        private set

    suspend fun run(program: List<Statement>) {
        try {
            execute(program, globals)
        } catch (error: PythonException) {
            if (error.line == null) error.line = line
            throw error
        }
    }

    // MARK: Instructions

    private suspend fun execute(body: List<Statement>, scope: Scope): Flow? {
        for (statement in body) execute(statement, scope)?.let { return it }
        return null
    }

    /** Vérifie l'arrêt demandé, et fait une courte pause si le calcul dure. */
    private suspend fun breathe() {
        coroutineContext.ensureActive()
        if (System.nanoTime() - sliceStart > SLICE) {
            delay(1)
            sliceStart = System.nanoTime()
        }
    }

    private suspend fun execute(statement: Statement, scope: Scope): Flow? {
        line = statement.line
        breathe()
        when (statement) {
            is Statement.Evaluate -> {
                val name = when (val value = evaluate(statement.expression, scope)) {
                    is PyValue.Method -> value.name
                    is PyValue.Builtin -> value.name
                    is PyValue.Function -> value.definition.name
                    else -> return null
                }
                fail("ajoute des parenthèses pour lancer « $name() ».")
            }
            is Statement.Assign -> assign(evaluate(statement.value, scope), statement.target, scope)
            is Statement.Augmented -> {
                val current = evaluate(statement.target, scope)
                assign(Arithmetic.apply(statement.op, current, evaluate(statement.value, scope)), statement.target, scope)
            }
            is Statement.Conditional -> {
                for (branch in statement.branches) {
                    line = branch.line
                    if (evaluate(branch.condition, scope).isTrue) return execute(branch.body, scope)
                }
                return execute(statement.otherwise, scope)
            }
            is Statement.While -> while (true) {
                line = statement.line
                breathe()
                if (!evaluate(statement.condition, scope).isTrue) return null
                when (val flow = execute(statement.body, scope)) {
                    null, Flow.Continue -> {}
                    Flow.Break -> return null
                    is Flow.Returned -> return flow
                }
            }
            is Statement.For -> {
                val value = evaluate(statement.items, scope)
                val item = itemReader(value)
                var index = 0L
                while (true) {
                    val next = item(index++) ?: return null
                    line = statement.line
                    breathe()
                    assign(next, statement.target, scope)
                    when (val flow = execute(statement.body, scope)) {
                        null, Flow.Continue -> {}
                        Flow.Break -> return null
                        is Flow.Returned -> return flow
                    }
                }
            }
            is Statement.Function -> store(PyValue.Function(statement.definition), statement.definition.name, scope)
            is Statement.Return -> return Flow.Returned(statement.value?.let { evaluate(it, scope) } ?: PyValue.None)
            is Statement.Break -> return Flow.Break
            is Statement.Continue -> return Flow.Continue
            is Statement.Global, is Statement.Pass -> {}
        }
        return null
    }

    /** Donne l'élément demandé d'une boucle, null à la fin. La liste peut changer pendant la boucle. */
    private fun itemReader(value: PyValue): (Long) -> PyValue? = when (value) {
        is PyValue.Range -> { index -> if (index < value.range.count) PyValue.Integer(value.range.at(index)) else null }
        is PyValue.Integer -> fail("on ne peut pas répéter un nombre. Écris range(…) autour.")
        is PyValue.PyList, is PyValue.Tuple, is PyValue.Text -> itemsOf(value).let { items -> { index -> items.getOrNull(index.toInt()) } }
        else -> fail("on ne peut pas parcourir ${value.typeName}.")
    }

    // MARK: Variables

    private fun store(value: PyValue, name: String, scope: Scope) {
        if (name == PythonLibrary.ROBOT) fail("« robot » est déjà pris, choisis un autre nom.")
        (if (scope.owns(name)) scope else globals).values[name] = value
    }

    private fun lookUp(name: String, scope: Scope): PyValue {
        if (scope.owns(name)) {
            scope.values[name]?.let { return it }
            if (name in globals.values) fail("pour changer « $name » dans la fonction, ajoute « global $name » au début.")
            fail("« $name » n'a pas encore de valeur.")
        }
        globals.values[name]?.let { return it }
        if (name == PythonLibrary.ROBOT) return PyValue.Robot
        if (name in PythonLibrary.functions) return PyValue.Builtin(name)
        if (name == "input") fail("« input » n'existe pas ici. Utilise le bouton du robot.")
        if (name in PythonLibrary.robotMethods) fail("écris « robot.$name » pour parler au robot.")
        val known = globals.values.keys + scope.values.keys + PythonLibrary.functions + listOf(PythonLibrary.ROBOT, "True", "False", "None")
        fail("je ne connais pas « $name »." + Suggestion.hint(name, known))
    }

    private suspend fun assign(value: PyValue, target: Expression, scope: Scope) {
        when {
            target is Expression.Name -> store(value, target.name, scope)
            target is Expression.Items && target.isTuple -> {
                val items = itemsOf(value).toList()
                if (items.size != target.items.size) fail("il y a ${target.items.size} variables mais ${items.size} valeurs.")
                target.items.forEachIndexed { index, part -> assign(items[index], part, scope) }
            }
            target is Expression.Index -> {
                val list = (evaluate(target.container, scope) as? PyValue.PyList)?.sequence
                    ?: fail("on ne peut changer une case que dans une liste.")
                val index = evaluate(target.index, scope)
                list[position(index, list.items.size.toLong()).toInt()] = value
            }
            else -> fail("on ne peut donner une valeur qu'à une variable.")
        }
    }

    private fun position(value: PyValue, count: Long): Long {
        val index = value.integer ?: fail("le numéro de case doit être un nombre entier.")
        if (index < -count || index >= count) {
            fail("la case $index n'existe pas : il y a $count élément${if (count > 1) "s" else ""}, et on compte à partir de 0.")
        }
        return if (index < 0) index + count else index
    }

    // MARK: Expressions

    private suspend fun evaluate(expression: Expression, scope: Scope): PyValue = when (expression) {
        is Expression.Constant -> expression.value
        is Expression.Name -> lookUp(expression.name, scope)
        is Expression.Formatted -> formatted(expression, scope)
        is Expression.Items -> PySequence(expression.items.map { evaluate(it, scope) })
            .let { if (expression.isTuple) PyValue.Tuple(it) else PyValue.PyList(it) }
        is Expression.Negate -> Arithmetic.negate(evaluate(expression.value, scope))
        is Expression.Not -> PyValue.Bool(!evaluate(expression.value, scope).isTrue)
        is Expression.Binary -> {
            val left = evaluate(expression.left, scope)
            Arithmetic.apply(expression.op, left, evaluate(expression.right, scope))
        }
        is Expression.Comparison -> {
            var left = evaluate(expression.first, scope)
            var result = true
            for ((op, next) in expression.chain) {
                val right = evaluate(next, scope)
                result = Arithmetic.compare(op, left, right)
                if (!result) break
                left = right
            }
            PyValue.Bool(result)
        }
        is Expression.And -> evaluate(expression.left, scope).let { if (it.isTrue) evaluate(expression.right, scope) else it }
        is Expression.Or -> evaluate(expression.left, scope).let { if (it.isTrue) it else evaluate(expression.right, scope) }
        is Expression.Ternary ->
            evaluate(if (evaluate(expression.condition, scope).isTrue) expression.then else expression.otherwise, scope)
        is Expression.Attribute -> attribute(expression.name, evaluate(expression.value, scope))
        is Expression.Index -> {
            val value = evaluate(expression.container, scope)
            val index = evaluate(expression.index, scope)
            if (value is PyValue.Range) PyValue.Integer(value.range.at(position(index, value.range.count)))
            else itemsOf(value).let { it[position(index, it.size.toLong()).toInt()] }
        }
        is Expression.Slice -> {
            val value = evaluate(expression.container, scope)
            val items = itemsOf(value)
            val start = bound(expression.from, 0, items.size, scope)
            val end = bound(expression.to, items.size, items.size, scope)
            val part = if (start < end) items.subList(start, end).toList() else emptyList()
            when (value) {
                is PyValue.Text -> PyValue.Text(part.joinToString("") { it.text })
                is PyValue.Tuple -> PyValue.Tuple(PySequence(part))
                else -> PyValue.PyList(PySequence(part))
            }
        }
        is Expression.Call -> {
            val callee = evaluate(expression.function, scope)
            val arguments = expression.arguments.map { evaluate(it, scope) }
            call(callee, arguments, expression.named.map { (name, value) -> name to evaluate(value, scope) })
        }
    }

    private suspend fun formatted(expression: Expression.Formatted, scope: Scope): PyValue {
        val text = StringBuilder()
        for (part in expression.parts) {
            when (part) {
                is FormatPart.Text -> text.append(part.text)
                is FormatPart.Value -> {
                    val value = evaluate(part.expression, scope)
                    text.append(if (part.decimals == null) value.text else {
                        val number = value.number ?: fail("ce format ne marche qu'avec un nombre, pas ${value.typeName}.")
                        "%.${part.decimals}f".format(java.util.Locale.ROOT, number)
                    })
                }
            }
            if (text.length > PyValue.MAXIMUM_TEXT) fail("le texte est trop long.")
        }
        return PyValue.Text(text.toString())
    }

    private suspend fun bound(expression: Expression?, default: Int, count: Int, scope: Scope): Int {
        if (expression == null) return default
        val value = evaluate(expression, scope).integer ?: fail("le numéro de case doit être un nombre entier.")
        val limited = value.coerceIn(-count.toLong(), count.toLong()).toInt()
        return if (limited < 0) count + limited else limited
    }

    private fun attribute(name: String, value: PyValue): PyValue {
        val known: Collection<String> = when (value) {
            PyValue.Robot -> PythonLibrary.robotMethods.keys
            is PyValue.PyList -> PythonLibrary.listMethods
            is PyValue.Text -> PythonLibrary.textMethods
            else -> emptyList()
        }
        if (name !in known) fail("« $name » n'existe pas pour ${value.typeName}." + Suggestion.hint(name, known))
        return PyValue.Method(value, name)
    }

    // MARK: Appels

    private suspend fun call(callee: PyValue, arguments: List<PyValue>, named: List<Pair<String, PyValue>>): PyValue {
        if (callee is PyValue.Function) return call(callee.definition, arguments, named)
        if (callee is PyValue.Method && callee.receiver == PyValue.Robot) {
            val values = bind(callee.name, PythonLibrary.robotMethods.getValue(callee.name), arguments, named)
            onWait(line)
            return robot.call(callee.name, values).also { sliceStart = System.nanoTime() }
        }
        val name = (callee as? PyValue.Method)?.name ?: (callee as? PyValue.Builtin)?.name
            ?: fail("${callee.typeName} n'est pas une fonction : enlève les parenthèses.")
        if (named.isNotEmpty()) fail("« $name » n'accepte pas de valeur avec un nom.")
        if (callee is PyValue.Method) return Methods.call(name, callee.receiver, arguments)
        return when (name) {
            "print" -> {
                onPrint(arguments.joinToString(" ") { it.text }.take(2000))
                PyValue.None
            }
            "attendre" -> {
                val seconds = arguments.singleOrNull()?.number ?: fail("donne la durée en secondes. Exemple : attendre(1)")
                if (seconds < 0) fail("la durée ne peut pas être négative.")
                onWait(line)
                delay((seconds.coerceAtMost(86_400.0) * 1000).toLong())
                sliceStart = System.nanoTime()
                PyValue.None
            }
            else -> Builtins.call(name, arguments)
        }
    }

    /** Associe les valeurs données aux paramètres. */
    private fun bind(function: String, parameters: List<String>, arguments: List<PyValue>,
                     named: List<Pair<String, PyValue>>): Map<String, PyValue> {
        if (arguments.size > parameters.size) {
            val limit = if (parameters.isEmpty()) "aucune valeur" else "au plus ${parameters.size} valeur${if (parameters.size > 1) "s" else ""}"
            fail("« $function » accepte $limit, et tu en donnes ${arguments.size}.")
        }
        val values = parameters.zip(arguments).toMap(HashMap())
        for ((name, value) in named) {
            if (name !in parameters) fail("« $function » n'a pas de valeur « $name »." + Suggestion.hint(name, parameters))
            if (values.put(name, value) != null) fail("« $name » est donné deux fois.")
        }
        return values
    }

    private suspend fun call(definition: FunctionDefinition, arguments: List<PyValue>, named: List<Pair<String, PyValue>>): PyValue {
        val callLine = line
        if (calls >= MAXIMUM_CALLS) fail("la fonction « ${definition.name} » s'appelle elle-même sans fin.")
        calls++
        try {
            val scope = Scope(definition)
            scope.values += bind(definition.name, definition.parameters.map { it.name }, arguments, named)
            for (parameter in definition.parameters) {
                if (parameter.name in scope.values) continue
                val default = parameter.default ?: fail("il manque la valeur « ${parameter.name} » pour « ${definition.name} ».")
                scope.values[parameter.name] = evaluate(default, globals)
            }
            val flow = execute(definition.body, scope)
            line = callLine
            return (flow as? Flow.Returned)?.value ?: PyValue.None
        } finally {
            calls--
        }
    }

    private companion object {
        const val MAXIMUM_CALLS = 200
        /** Durée de calcul continu avant une courte pause, en nanosecondes. */
        const val SLICE = 5_000_000L
    }
}
