package fr.blockwork.python

import fr.blockwork.i18n.tr

internal sealed interface Token {
    data class Name(val text: String) : Token
    data class Keyword(val text: String) : Token
    data class Integer(val value: Long) : Token
    data class Decimal(val value: Double) : Token
    data class Text(val value: String) : Token
    /** Texte f"…" : contenu, accolades comprises. */
    data class Formatted(val raw: String) : Token
    data class Op(val symbol: String) : Token
    data object Newline : Token
    data object Indent : Token
    data object Dedent : Token
    data object End : Token
}

internal class LocatedToken(val token: Token, val line: Int)

internal object Keywords {
    val supported = setOf("and", "or", "not", "in", "is", "if", "elif", "else", "for", "while", "break", "continue", "pass",
        "def", "return", "global", "True", "False", "None")
    val unsupported = setOf("import", "from", "class", "try", "except", "finally", "raise", "with", "lambda", "yield", "async",
        "await", "del", "assert", "nonlocal", "as")
}

private const val DOUBLE_QUOTES = "\"“”"
private const val SINGLE_QUOTES = "'‘’"

internal fun isDigit(c: Char?) = c != null && c in '0'..'9'

/** Découpe le texte en mots, et l'indentation en blocs. */
internal class Lexer private constructor(source: String, private var line: Int) {
    private val text = source.replace("\r\n", "\n").replace('\r', '\n')
    private var index = 0
    private val tokens = mutableListOf<LocatedToken>()
    /** Parenthèses ouvertes et leur ligne : une instruction peut continuer tant qu'il en reste. */
    private val open = mutableListOf<Pair<Char, Int>>()
    private val indents = mutableListOf(0)

    private fun at(offset: Int = 0): Char? = text.getOrNull(index + offset)
    private fun add(token: Token) { tokens += LocatedToken(token, line) }

    private fun run(): List<LocatedToken> {
        readIndentation()
        while (true) {
            val c = at() ?: break
            when {
                c == '\n' -> {
                    index++
                    if (open.isEmpty()) {
                        val last = tokens.lastOrNull()?.token
                        if (last != null && last != Token.Newline && last != Token.Indent && last != Token.Dedent) add(Token.Newline)
                        line++
                        readIndentation()
                    } else line++
                }
                c == ' ' || c == '\t' || c == '\u00A0' -> index++
                c == '#' -> while (at() != null && at() != '\n') index++
                c in DOUBLE_QUOTES || c in SINGLE_QUOTES -> add(Token.Text(readString(raw = false)))
                c.isLetter() || c == '_' -> readWord()
                isDigit(c) || (c == '.' && isDigit(at(1))) -> readNumber()
                else -> readOperator()
            }
        }
        open.lastOrNull()?.let { (symbol, line) -> fail(tr("la parenthèse « $symbol » n'est pas refermée.", "the bracket “$symbol” is not closed."), line) }
        if (tokens.isNotEmpty() && tokens.last().token != Token.Newline) add(Token.Newline)
        repeat(indents.size - 1) { add(Token.Dedent) }
        add(Token.End)
        return tokens
    }

    private fun readIndentation() {
        var width = 0
        var cursor = index
        while (cursor < text.length) {
            when (text[cursor]) {
                ' ', '\u00A0' -> width += 1
                '\t' -> width += 4
                else -> {
                    index = cursor
                    // Une ligne vide ou un commentaire ne change pas le bloc.
                    if (text[cursor] != '\n' && text[cursor] != '#') apply(width)
                    return
                }
            }
            cursor++
        }
        index = cursor
    }

    private fun apply(width: Int) {
        if (width > indents.last()) {
            indents += width
            add(Token.Indent)
        }
        while (width < indents.last()) {
            indents.removeAt(indents.size - 1)
            add(Token.Dedent)
        }
        if (width != indents.last()) {
            fail(tr("le décalage de cette ligne ne correspond à aucun bloc. Aligne-la avec les autres.", "the indentation of this line matches no block. Line it up with the others."), line)
        }
    }

    private fun readWord() {
        val start = index
        while (at()?.let { it.isLetter() || it == '_' || isDigit(it) } == true) index++
        val word = text.substring(start, index)
        val next = at()
        when {
            (word == "f" || word == "F") && next != null && (next in DOUBLE_QUOTES || next == '\'') ->
                add(Token.Formatted(readString(raw = true)))
            word in Keywords.supported -> add(Token.Keyword(word))
            word in Keywords.unsupported -> {
                val extra = if (word == "import" || word == "from") tr(" Le robot est déjà là, pas besoin d'importer.", " The robot is already here, no need to import.") else ""
                fail(tr("« $word » n'existe pas dans ce Python.$extra", "“$word” does not exist in this Python.$extra"), line)
            }
            else -> add(Token.Name(word))
        }
    }

    private fun readNumber() {
        val number = StringBuilder()
        var isDecimal = false
        while (true) {
            val c = at() ?: break
            if (isDigit(c)) number.append(c)
            else if (c == '.' && !isDecimal) {
                isDecimal = true
                number.append(c)
            } else if (c != '_') break
            index++
        }
        at()?.let { if (it.isLetter()) fail(tr("un nom ne peut pas commencer par un chiffre : « $number$it… ».", "a name can't start with a digit: “$number$it…”."), line) }
        val token = if (isDecimal) number.toString().toDoubleOrNull()?.takeIf { it.isFinite() }?.let(Token::Decimal)
        else number.toString().toLongOrNull()?.let(Token::Integer)
        add(token ?: fail(tr("le nombre « $number » n'est pas valide ou est trop grand.", "the number “$number” is not valid or is too big."), line))
    }

    /** Avec `raw`, les échappements sont gardés pour être lus après le découpage des accolades. */
    private fun readString(raw: Boolean): String {
        // Les guillemets typographiques du clavier valent des guillemets droits.
        val closers = if (at()!! in DOUBLE_QUOTES) DOUBLE_QUOTES else SINGLE_QUOTES
        if (at(1)?.let { it in closers } == true && at(2)?.let { it in closers } == true) {
            fail(tr("les textes sur plusieurs lignes (trois guillemets) n'existent pas dans ce Python.", "texts on several lines (triple quotes) do not exist in this Python."), line)
        }
        index++
        val result = StringBuilder()
        while (true) {
            val c = at()
            if (c == null || c == '\n') fail(tr("il manque un guillemet à la fin du texte.", "a quote is missing at the end of the text."), line)
            index++
            if (c in closers) return result.toString()
            val next = at()
            if (c == '\\' && next != null && next != '\n') {
                index++
                result.append(if (raw) "\\$next" else unescape(next))
            } else result.append(c)
        }
    }

    private fun readOperator() {
        val c = at()!!
        val symbol = operators.firstOrNull { text.startsWith(it, index) } ?: when (c) {
            ';' -> fail(tr("écris une seule instruction par ligne, sans « ; ».", "write one instruction per line, without “;”."), line)
            '{', '}' -> fail(tr("les accolades n'existent pas dans ce Python. Pour un bloc, décale les lignes.", "curly brackets do not exist in this Python. For a block, indent the lines."), line)
            '!' -> fail(tr("pour dire « différent », écris « != ». Pour dire « non », écris « not ».", "to say “different”, write “!=”. To say “not”, write “not”."), line)
            else -> fail(tr("le signe « $c » n'est pas reconnu.", "the sign “$c” is not recognized."), line)
        }
        if (c == '(' || c == '[') open += c to line
        else if (c == ')' || c == ']') {
            if (open.lastOrNull()?.first != (if (c == ')') '(' else '[')) fail(tr("il y a un « $symbol » en trop.", "there is an extra “$symbol”."), line)
            open.removeAt(open.size - 1)
        }
        index += symbol.length
        add(Token.Op(symbol))
    }

    companion object {
        private val operators = listOf("**=", "//=", "**", "//", "==", "!=", "<=", ">=", "+=", "-=", "*=", "/=", "%=",
            "+", "-", "*", "/", "%", "<", ">", "=", "(", ")", "[", "]", ",", ":", ".")

        fun tokenize(source: String, firstLine: Int = 1) = Lexer(source, firstLine).run()

        fun unescape(c: Char) = when (c) {
            'n' -> "\n"
            't' -> "\t"
            '\\', '"', '\'' -> c.toString()
            else -> "\\$c"
        }
    }
}
