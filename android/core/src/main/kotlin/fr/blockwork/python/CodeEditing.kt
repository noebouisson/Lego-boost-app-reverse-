package fr.blockwork.python

import fr.blockwork.i18n.perLanguage
import fr.blockwork.i18n.tr

/** Morceau de code à insérer d'un toucher. « | » marque la place du curseur. */
data class CodeSnippet(
    val label: String,
    val code: String,
    /** Vrai pour une ligne entière, faux pour une valeur placée au curseur. */
    val isStatement: Boolean,
) {
    companion object {
        private fun line(label: String, code: String) = CodeSnippet(label, code, true)
        private fun value(label: String, code: String) = CodeSnippet(label, code, false)

        val all by perLanguage { listOf(
            line(tr("avance", "forward"), tr("robot.avance(1|)", "robot.forward(1|)")),
            line(tr("recule", "backward"), tr("robot.recule(1|)", "robot.backward(1|)")),
            line(tr("tourne", "turn"), tr("robot.tourne(1|)", "robot.turn(1|)")),
            line(tr("lumière", "light"), tr("robot.lumiere(\"vert|\")", "robot.light(\"green|\")")),
            line(tr("son", "sound"), tr("robot.son(\"bip|\")", "robot.sound(\"beep|\")")),
            line(tr("attendre", "wait"), tr("attendre(1|)", "wait(1|)")),
            line(tr("démarre", "start"), tr("robot.demarre()|", "robot.start()|")),
            line("stop", "robot.stop()|"),
            line("for", "for i in range(3|):\n    "),
            line("while", "while |:\n    "),
            line("if", "if |:\n    "),
            line("else", "else:\n    |"),
            line("def", "def |():\n    "),
            value("distance", "robot.distance()|"),
            value(tr("couleur", "color"), tr("robot.couleur()|", "robot.color()|")),
            value(tr("bouton", "button"), tr("robot.bouton()|", "robot.button()|")),
            value(tr("secoué", "shaken"), tr("robot.secoue()|", "robot.shaken()|")),
            value("==", " == |"),
            value("<", " < |"),
            value("not", "not |"),
            value("and", " and |"),
            line("print", "print(|)"),
        ) }
    }
}

/** Opérations sur le texte de l'éditeur. */
object CodeEditing {
    private const val INDENT = "    "

    /** Remplace `start` (compris) à `end` (exclu), puis place le curseur. */
    data class Edit(val start: Int, val end: Int, val replacement: String, val cursor: Int) {
        fun applied(text: String) = text.replaceRange(start, end, replacement)
    }

    private fun lineStart(text: String, at: Int) = text.lastIndexOf('\n', at - 1) + 1
    private fun lineEnd(text: String, at: Int) = text.indexOf('\n', at).let { if (it < 0) text.length else it }
    private fun indentation(line: String) = line.takeWhile { it == ' ' }
    private fun opensBlock(line: String) = line.trim().endsWith(":")

    /** Retour à la ligne qui garde le décalage, et l'augmente après « : ». */
    fun newline(text: String, start: Int, end: Int = start): Edit {
        val before = text.substring(lineStart(text, start), start)
        val replacement = "\n" + indentation(before) + if (opensBlock(before)) INDENT else ""
        return Edit(start, end, replacement, start + replacement.length)
    }

    /** Effacement en début de ligne : enlève un décalage entier. Null si l'effacement normal convient. */
    fun backspace(text: String, cursor: Int): Edit? {
        val start = lineStart(text, cursor)
        val column = cursor - start
        if (column == 0 || text.substring(start, cursor).any { it != ' ' }) return null
        val count = (column - 1) % INDENT.length + 1
        return Edit(cursor - count, cursor, "", cursor - count)
    }

    fun insert(snippet: CodeSnippet, text: String, start: Int, end: Int = start): Edit {
        if (!snippet.isStatement) return place(snippet.code, start, end)
        val from = lineStart(text, start)
        val to = lineEnd(text, start)
        val line = text.substring(from, to)
        val isBlank = line.isBlank()
        var indent = indentation(line) + if (!isBlank && opensBlock(line)) INDENT else ""
        // « else » se place un cran moins à droite que le bloc qu'il suit.
        if (snippet.code.startsWith("else")) indent = indent.dropLast(INDENT.length)
        val code = indent + snippet.code.replace("\n", "\n$indent")
        return if (isBlank) place(code, from, to) else place("\n$code", to, to)
    }

    private fun place(code: String, start: Int, end: Int) =
        Edit(start, end, code.replace("|", ""), start + code.substringBefore('|').length)

    // MARK: Coloration

    enum class Highlight { KEYWORD, BUILTIN, STRING, NUMBER, COMMENT }

    /** Couleur d'une partie du texte, de `start` (compris) à `end` (exclu). */
    data class Colored(val start: Int, val end: Int, val kind: Highlight)

    /** Couleurs du code. Tolère un programme incomplet, contrairement à l'analyse. */
    fun highlights(text: String): List<Colored> {
        val result = mutableListOf<Colored>()
        var index = 0
        fun isWord(c: Char?) = c != null && (c.isLetterOrDigit() || c == '_')
        while (index < text.length) {
            val start = index
            val c = text[index]
            val kind = when {
                c == '#' -> {
                    index = lineEnd(text, index)
                    Highlight.COMMENT
                }
                c == '"' || c == '\'' -> {
                    index++
                    while (index < text.length && text[index] != c && text[index] != '\n') {
                        index += if (text[index] == '\\' && text.getOrNull(index + 1) != '\n') 2 else 1
                    }
                    index = index.coerceAtMost(text.length)
                    if (text.getOrNull(index) == c) index++
                    Highlight.STRING
                }
                isDigit(c) -> {
                    while (isDigit(text.getOrNull(index)) || (text.getOrNull(index) == '.' && isDigit(text.getOrNull(index + 1)))) index++
                    Highlight.NUMBER
                }
                isWord(c) -> {
                    while (isWord(text.getOrNull(index))) index++
                    val word = text.substring(start, index)
                    val isRobotCommand = text.getOrNull(start - 1) == '.' && PythonLibrary.command(word) != null
                    if (word in Keywords.supported) Highlight.KEYWORD
                    else if (word == PythonLibrary.ROBOT || word in PythonLibrary.functions || isRobotCommand) Highlight.BUILTIN
                    else null
                }
                else -> {
                    index++
                    null
                }
            }
            if (kind != null) result += Colored(start, index, kind)
        }
        return result
    }
}
