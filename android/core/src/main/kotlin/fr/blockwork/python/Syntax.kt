package fr.blockwork.python

internal sealed interface FormatPart {
    class Text(val text: String) : FormatPart
    /** Valeur, et nombre de décimales pour « :.2f ». */
    class Value(val expression: Expression, val decimals: Int?) : FormatPart
}

internal sealed interface Expression {
    class Constant(val value: PyValue) : Expression
    class Name(val name: String) : Expression
    class Formatted(val parts: List<FormatPart>) : Expression
    class Items(val items: List<Expression>, val isTuple: Boolean) : Expression
    class Negate(val value: Expression) : Expression
    class Not(val value: Expression) : Expression
    class Binary(val op: String, val left: Expression, val right: Expression) : Expression
    class Comparison(val first: Expression, val chain: List<Pair<String, Expression>>) : Expression
    class And(val left: Expression, val right: Expression) : Expression
    class Or(val left: Expression, val right: Expression) : Expression
    class Ternary(val condition: Expression, val then: Expression, val otherwise: Expression) : Expression
    class Call(val function: Expression, val arguments: List<Expression>, val named: List<Pair<String, Expression>>) : Expression
    class Attribute(val value: Expression, val name: String) : Expression
    class Index(val container: Expression, val index: Expression) : Expression
    class Slice(val container: Expression, val from: Expression?, val to: Expression?) : Expression
}

internal class Branch(val condition: Expression, val line: Int, val body: List<Statement>)

internal sealed interface Statement {
    val line: Int

    class Evaluate(override val line: Int, val expression: Expression) : Statement
    class Assign(override val line: Int, val target: Expression, val value: Expression) : Statement
    class Augmented(override val line: Int, val target: Expression, val op: String, val value: Expression) : Statement
    /** Branches « si / sinon si », puis « sinon ». */
    class Conditional(override val line: Int, val branches: List<Branch>, val otherwise: List<Statement>) : Statement
    class While(override val line: Int, val condition: Expression, val body: List<Statement>) : Statement
    class For(override val line: Int, val target: Expression, val items: Expression, val body: List<Statement>) : Statement
    class Function(override val line: Int, val definition: FunctionDefinition) : Statement
    class Return(override val line: Int, val value: Expression?) : Statement
    class Global(override val line: Int, val names: List<String>) : Statement
    class Break(override val line: Int) : Statement
    class Continue(override val line: Int) : Statement
    class Pass(override val line: Int) : Statement
}

internal class Parameter(val name: String, val default: Expression?)

internal class FunctionDefinition(val name: String, val parameters: List<Parameter>, val body: List<Statement>) {
    /** Noms créés dans la fonction, donc invisibles du reste du programme. */
    val locals: Set<String>

    init {
        val assigned = parameters.mapTo(mutableSetOf()) { it.name }
        val globals = mutableSetOf<String>()
        fun target(expression: Expression) {
            if (expression is Expression.Name) assigned += expression.name
            if (expression is Expression.Items) expression.items.forEach(::target)
        }
        fun collect(body: List<Statement>) {
            for (statement in body) when (statement) {
                is Statement.Assign -> target(statement.target)
                is Statement.Augmented -> target(statement.target)
                is Statement.Conditional -> { statement.branches.forEach { collect(it.body) }; collect(statement.otherwise) }
                is Statement.While -> collect(statement.body)
                is Statement.For -> { target(statement.target); collect(statement.body) }
                is Statement.Function -> assigned += statement.definition.name
                is Statement.Global -> globals += statement.names
                else -> {}
            }
        }
        collect(body)
        locals = assigned - globals
    }
}
