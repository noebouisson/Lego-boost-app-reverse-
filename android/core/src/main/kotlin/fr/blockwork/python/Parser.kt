package fr.blockwork.python

import fr.blockwork.python.Token.Keyword
import fr.blockwork.python.Token.Op

/** Construit l'arbre du programme à partir des mots. */
internal class Parser private constructor(private val tokens: List<LocatedToken>) {
    private var index = 0
    private var depth = 0
    private var loopDepth = 0
    private var functionDepth = 0

    companion object {
        /** Au-delà, l'analyse récursive risquerait de déborder la pile. */
        private const val MAXIMUM_DEPTH = 60

        fun parse(source: String): List<Statement> {
            val parser = Parser(Lexer.tokenize(source))
            val program = mutableListOf<Statement>()
            while (parser.token != Token.End) program += parser.statement()
            return program
        }
    }

    // MARK: Lecture

    private val token get() = tokens[index].token
    private val line get() = tokens[index].line
    /** Ligne du dernier mot lu : là où il manque quelque chose. */
    private val previousLine get() = if (index > 0) tokens[index - 1].line else line

    private fun advance() { if (index < tokens.size - 1) index++ }
    private fun accept(wanted: Token): Boolean = (token == wanted).also { if (it) advance() }

    private inline fun <T> nested(body: () -> T): T {
        depth++
        try {
            if (depth > MAXIMUM_DEPTH) fail("trop de choses imbriquées. Découpe en plusieurs lignes.", line)
            return body()
        } finally {
            depth--
        }
    }

    private fun describe(token: Token) = when (token) {
        is Token.Name -> "« ${token.text} »"
        is Keyword -> "« ${token.text} »"
        is Op -> "« ${token.symbol} »"
        is Token.Integer -> "« ${token.value} »"
        is Token.Decimal -> "« ${token.value} »"
        is Token.Text -> "« \"${token.value}\" »"
        is Token.Formatted -> "« \"${token.raw}\" »"
        Token.Newline, Token.End -> "la fin de la ligne"
        Token.Indent, Token.Dedent -> "un décalage"
    }

    private fun name(after: String): String {
        val found = token
        if (found is Token.Name) return found.text.also { advance() }
        if (found is Keyword) fail("« ${found.text} » est un mot réservé, choisis un autre nom.", line)
        fail("il manque un nom après « $after ».", previousLine)
    }

    // MARK: Instructions

    private fun statement(): Statement {
        val start = line
        val first = token
        if (first == Token.Indent) fail("cette ligne est trop décalée vers la droite.", start)
        return when ((first as? Keyword)?.text) {
            "if" -> conditional(start)
            "while" -> {
                advance()
                val condition = condition()
                Statement.While(start, condition, loopBody("while"))
            }
            "for" -> {
                advance()
                val target = loopTarget()
                if (!accept(Keyword("in"))) fail("il manque « in ». Exemple : for i in range(3):", previousLine)
                val items = expressionList()
                Statement.For(start, target, items, loopBody("for"))
            }
            "def" -> function(start)
            "elif", "else" -> fail("ce ${describe(first)} n'a pas de « if » juste au-dessus, au même niveau.", start)
            else -> simpleStatement().also { endOfLine() }
        }
    }

    private fun endOfLine() {
        if (accept(Token.Newline)) return
        val word = (token as? Keyword)?.text
        if (word in setOf("for", "while", "if", "def")) fail("« $word » doit commencer une nouvelle ligne.", line)
        if (token == Op("=")) fail("on ne peut donner une valeur qu'à une variable.", line)
        if (token == Op(":")) fail("ce « : » n'a rien à faire ici.", line)
        fail("je ne comprends pas ${describe(token)} à cet endroit.", line)
    }

    private fun simpleStatement(): Statement {
        val start = line
        when (val word = (token as? Keyword)?.text) {
            "pass" -> { advance(); return Statement.Pass(start) }
            "break", "continue" -> {
                if (loopDepth == 0) fail("« $word » ne marche que dans une boucle.", line)
                advance()
                return if (word == "break") Statement.Break(start) else Statement.Continue(start)
            }
            "return" -> {
                if (functionDepth == 0) fail("« return » ne marche que dans une fonction.", line)
                advance()
                return Statement.Return(start, if (token == Token.Newline) null else expressionList())
            }
            "global" -> {
                advance()
                val names = mutableListOf(name("global"))
                while (accept(Op(","))) names += name(",")
                return Statement.Global(start, names)
            }
        }
        val target = expressionList()
        val symbol = (token as? Op)?.symbol ?: return Statement.Evaluate(start, target)
        if (symbol == "=") {
            checkTarget(target)
            advance()
            return Statement.Assign(start, target, expressionList())
        }
        if (symbol.length >= 2 && symbol.endsWith("=") && symbol !in setOf("==", "!=", "<=", ">=")) {
            if (target is Expression.Items && target.isTuple) fail("« $symbol » ne marche qu'avec une seule variable.", line)
            checkTarget(target)
            advance()
            return Statement.Augmented(start, target, symbol.dropLast(1), expressionList())
        }
        return Statement.Evaluate(start, target)
    }

    private fun checkTarget(target: Expression) {
        if (target is Expression.Name || target is Expression.Index) return
        if (target is Expression.Items && target.isTuple) return target.items.forEach(::checkTarget)
        fail("on ne peut donner une valeur qu'à une variable.", line)
    }

    private fun condition(): Expression {
        val result = expression()
        if (token == Op("=")) fail("pour comparer, écris « == » (deux fois égal).", line)
        return result
    }

    private fun conditional(first: Int): Statement {
        val branches = mutableListOf<Branch>()
        do {
            val start = line
            advance()
            val test = condition()
            branches += Branch(test, start, block(if (branches.isEmpty()) "if" else "elif"))
        } while (token == Keyword("elif"))
        if (!accept(Keyword("else"))) return Statement.Conditional(first, branches, emptyList())
        if (token == Keyword("if")) fail("pour « sinon si », écris « elif ».", line)
        return Statement.Conditional(first, branches, block("else"))
    }

    private fun loopTarget(): Expression {
        val names = mutableListOf<Expression>(Expression.Name(name("for")))
        while (accept(Op(","))) names += Expression.Name(name(","))
        return names.singleOrNull() ?: Expression.Items(names, isTuple = true)
    }

    private fun loopBody(after: String): List<Statement> {
        loopDepth++
        try { return block(after) } finally { loopDepth-- }
    }

    private fun function(start: Int): Statement {
        advance()
        val functionName = name("def")
        if (!accept(Op("("))) fail("il manque les parenthèses. Exemple : def $functionName():", previousLine)
        val parameters = mutableListOf<Parameter>()
        while (token != Op(")")) {
            val parameter = name("(")
            if (parameters.any { it.name == parameter }) fail("le nom « $parameter » est utilisé deux fois.", line)
            val default = if (accept(Op("="))) expression() else null
            if (default == null && parameters.lastOrNull()?.default != null) {
                fail("« $parameter » doit avoir une valeur par défaut, comme celui d'avant.", line)
            }
            parameters += Parameter(parameter, default)
            if (!accept(Op(","))) break
        }
        if (!accept(Op(")"))) fail("il manque « ) ».", previousLine)
        // Une boucle autour de la fonction ne compte pas à l'intérieur.
        val outerLoops = loopDepth
        loopDepth = 0
        functionDepth++
        try {
            return Statement.Function(start, FunctionDefinition(functionName, parameters, block("def")))
        } finally {
            loopDepth = outerLoops
            functionDepth--
        }
    }

    private fun block(after: String): List<Statement> {
        if (!accept(Op(":"))) fail("il manque « : » à la fin de la ligne du « $after ».", previousLine)
        return nested {
            // Bloc sur la même ligne : if x: robot.stop()
            if (!accept(Token.Newline)) return@nested listOf(simpleStatement()).also { endOfLine() }
            if (!accept(Token.Indent)) {
                fail("décale la ligne après le « $after » avec 4 espaces.", if (token == Token.End) previousLine else line)
            }
            val body = mutableListOf<Statement>()
            while (!accept(Token.Dedent)) body += statement()
            body
        }
    }

    // MARK: Expressions

    /** Une valeur, ou plusieurs séparées par des virgules. */
    private fun expressionList(): Expression {
        val first = expression()
        if (token != Op(",")) return first
        val items = mutableListOf(first)
        while (accept(Op(","))) {
            if (token == Token.Newline || token == Op("=") || token == Op(")")) break
            items += expression()
        }
        return Expression.Items(items, isTuple = true)
    }

    private fun expression(): Expression = nested {
        val value = or()
        if (!accept(Keyword("if"))) return@nested value
        val condition = or()
        if (!accept(Keyword("else"))) fail("il manque « else » après ce « if ».", previousLine)
        Expression.Ternary(condition, value, expression())
    }

    private fun or(): Expression {
        var left = and()
        while (accept(Keyword("or"))) left = Expression.Or(left, and())
        return left
    }

    private fun and(): Expression {
        var left = not()
        while (accept(Keyword("and"))) left = Expression.And(left, not())
        return left
    }

    private fun not(): Expression =
        if (accept(Keyword("not"))) Expression.Not(nested { not() }) else comparison()

    private fun comparison(): Expression {
        val left = sum()
        val chain = mutableListOf<Pair<String, Expression>>()
        while (true) chain += (comparisonOperator() ?: break) to sum()
        return if (chain.isEmpty()) left else Expression.Comparison(left, chain)
    }

    private fun comparisonOperator(): String? {
        val found = token
        return when {
            found is Op && found.symbol in setOf("==", "!=", "<", ">", "<=", ">=") -> found.symbol.also { advance() }
            accept(Keyword("in")) -> "in"
            accept(Keyword("is")) -> if (accept(Keyword("not"))) "!=" else "=="
            found == Keyword("not") && tokens[index + 1].token == Keyword("in") -> { advance(); advance(); "not in" }
            else -> null
        }
    }

    private fun sum() = leftAssociative(setOf("+", "-"), ::product)
    private fun product(): Expression = leftAssociative(setOf("*", "/", "//", "%"), ::unary)

    private fun leftAssociative(symbols: Set<String>, operand: () -> Expression): Expression {
        var left = operand()
        var length = 0
        while (true) {
            val symbol = (token as? Op)?.symbol?.takeIf { it in symbols } ?: return left
            if (++length > 200) fail("calcul trop long. Découpe-le en plusieurs lignes.", line)
            advance()
            left = Expression.Binary(symbol, left, operand())
        }
    }

    private fun unary(): Expression {
        if (accept(Op("-"))) return Expression.Negate(nested { unary() })
        if (accept(Op("+"))) return nested { unary() }
        val base = postfix()
        return if (accept(Op("**"))) Expression.Binary("**", base, nested { unary() }) else base
    }

    private fun postfix(): Expression {
        var value = atom()
        while (true) value = when {
            accept(Op("(")) -> call(value)
            accept(Op(".")) -> Expression.Attribute(value, name("."))
            accept(Op("[")) -> subscripted(value)
            else -> return value
        }
    }

    private fun call(function: Expression): Expression {
        val arguments = mutableListOf<Expression>()
        val named = mutableListOf<Pair<String, Expression>>()
        while (token != Op(")")) {
            val first = token
            if (first is Token.Name && tokens[index + 1].token == Op("=")) {
                advance()
                advance()
                named += first.text to expression()
            } else {
                if (named.isNotEmpty()) fail("mets les valeurs sans nom avant celles avec un nom.", line)
                arguments += expression()
            }
            checkComprehension()
            if (!accept(Op(","))) break
        }
        if (!accept(Op(")"))) fail("il manque une virgule ou « ) » avant ${describe(token)}.", line)
        return Expression.Call(function, arguments, named)
    }

    private fun subscripted(value: Expression): Expression {
        val from = if (token != Op(":")) expression() else null
        if (accept(Op(":"))) {
            val to = if (token == Op("]")) null else expression()
            if (!accept(Op("]"))) fail("il manque « ] ».", previousLine)
            return Expression.Slice(value, from, to)
        }
        if (from == null || !accept(Op("]"))) fail("il manque « ] ».", previousLine)
        return Expression.Index(value, from)
    }

    private fun checkComprehension() {
        if (token == Keyword("for")) {
            fail("ce Python ne connaît pas « for » dans une liste. Écris une boucle sur plusieurs lignes.", line)
        }
    }

    private fun atom(): Expression {
        val start = line
        val first = token
        if (first == Token.Newline || first == Token.End) fail("la ligne n'est pas finie, il manque une valeur.", previousLine)
        advance()
        return when {
            first is Token.Integer -> Expression.Constant(PyValue.Integer(first.value))
            first is Token.Decimal -> Expression.Constant(PyValue.Decimal(first.value))
            first is Token.Name -> Expression.Name(first.text)
            first is Token.Formatted -> nested { formatted(first.raw, start) }
            first is Token.Text -> {
                val whole = StringBuilder(first.value)
                while (true) whole.append((token as? Token.Text)?.value ?: break).also { advance() }
                Expression.Constant(PyValue.Text(whole.toString()))
            }
            first == Keyword("True") -> Expression.Constant(PyValue.Bool(true))
            first == Keyword("False") -> Expression.Constant(PyValue.Bool(false))
            first == Keyword("None") -> Expression.Constant(PyValue.None)
            first == Op("(") -> {
                if (accept(Op(")"))) return Expression.Items(emptyList(), isTuple = true)
                val value = expressionList()
                checkComprehension()
                if (!accept(Op(")"))) fail("il manque « ) » avant ${describe(token)}.", line)
                value
            }
            first == Op("[") -> {
                val items = mutableListOf<Expression>()
                while (token != Op("]")) {
                    items += expression()
                    checkComprehension()
                    if (!accept(Op(","))) break
                }
                if (!accept(Op("]"))) fail("il manque une virgule ou « ] » avant ${describe(token)}.", line)
                Expression.Items(items, isTuple = false)
            }
            else -> fail("je ne comprends pas ${describe(first)} à cet endroit.", start)
        }
    }

    /** Découpe le contenu d'un texte f"…" : {valeur} et {valeur:.2f}. */
    private fun formatted(raw: String, line: Int): Expression {
        val parts = mutableListOf<FormatPart>()
        val text = StringBuilder()
        fun flush() {
            if (text.isNotEmpty()) parts += FormatPart.Text(text.toString())
            text.clear()
        }
        var index = 0
        while (index < raw.length) {
            val c = raw[index]
            val next = raw.getOrNull(index + 1)
            when {
                c == '\\' && next != null -> { text.append(Lexer.unescape(next)); index += 2 }
                (c == '{' || c == '}') && next == c -> { text.append(c); index += 2 }
                c == '}' -> fail("il y a un « } » en trop dans le texte.", line)
                c == '{' -> {
                    val end = raw.indexOf('}', index)
                    if (end < 0) fail("il manque « } » dans le texte.", line)
                    var code = raw.substring(index + 1, end)
                    var decimals: Int? = null
                    val colon = code.lastIndexOf(':')
                    if (colon >= 0 && ']' !in code.substring(colon)) {
                        val format = code.substring(colon + 1)
                        decimals = Regex("""\.(\d{1,2})f""").matchEntire(format)?.groupValues?.get(1)?.toInt()?.takeIf { it <= 10 }
                            ?: fail("format inconnu « $format ». Exemple : {x:.2f}", line)
                        code = code.substring(0, colon)
                    }
                    if (code.isBlank()) fail("il manque une valeur entre « { » et « } ».", line)
                    flush()
                    val parser = Parser(Lexer.tokenize(code.trim(), line))
                    val value = parser.expression()
                    if (parser.token != Token.Newline) fail("je ne comprends pas « {$code} ».", line)
                    parts += FormatPart.Value(value, decimals)
                    index = end + 1
                }
                else -> { text.append(c); index++ }
            }
        }
        flush()
        return Expression.Formatted(parts)
    }
}
