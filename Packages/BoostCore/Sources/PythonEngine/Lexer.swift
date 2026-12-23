import Foundation
import Localization

enum Token: Equatable {
    case name(String)
    case keyword(String)
    case int(Int)
    case float(Double)
    case string(String)
    /// Texte f"…" : contenu, accolades comprises.
    case formatted(String)
    case op(String)
    case newline, indent, dedent, end
}

struct LocatedToken {
    var token: Token
    var line: Int
}

enum Keywords {
    static let supported: Set<String> = [
        "and", "or", "not", "in", "is", "if", "elif", "else", "for", "while", "break", "continue", "pass",
        "def", "return", "global", "True", "False", "None",
    ]
    static let unsupported: Set<String> = [
        "import", "from", "class", "try", "except", "finally", "raise", "with", "lambda", "yield", "async",
        "await", "del", "assert", "nonlocal", "as",
    ]
}

/// Découpe le texte en mots, et l'indentation en blocs.
struct Lexer {
    private let characters: [Character]
    private var index = 0
    private var line = 1
    private var tokens: [LocatedToken] = []
    /// Lignes des parenthèses ouvertes : une instruction peut continuer tant qu'il en reste.
    private var open: [(symbol: Character, line: Int)] = []
    private var indents = [0]

    static func tokenize(_ source: String, firstLine: Int = 1) throws -> [LocatedToken] {
        var lexer = Lexer(source)
        lexer.line = firstLine
        return try lexer.run()
    }

    private init(_ source: String) {
        characters = Array(source.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n"))
    }

    private var current: Character? { index < characters.count ? characters[index] : nil }
    private func peek(_ offset: Int = 1) -> Character? {
        index + offset < characters.count ? characters[index + offset] : nil
    }

    private mutating func add(_ token: Token) { tokens.append(LocatedToken(token: token, line: line)) }

    private mutating func run() throws -> [LocatedToken] {
        try readIndentation()
        while let c = current {
            switch c {
            case "\n":
                index += 1
                if open.isEmpty {
                    if let last = tokens.last?.token, last != .newline, last != .indent, last != .dedent { add(.newline) }
                    line += 1
                    try readIndentation()
                } else {
                    line += 1
                }
            case " ", "\t", "\u{00A0}":
                index += 1
            case "#":
                while let c = current, c != "\n" { index += 1 }
            case "\"", "'", "“", "”", "‘", "’":
                add(.string(try readString(raw: false)))
            default:
                if c.isLetter || c == "_" {
                    try readWord()
                } else if Self.isDigit(c) || (c == "." && peek().map(Self.isDigit) == true) {
                    try readNumber()
                } else {
                    try readOperator()
                }
            }
        }
        if let first = open.last {
            throw PythonError(tr("la parenthèse « \(first.symbol) » n'est pas refermée.", "the bracket “\(first.symbol)” is not closed."), line: first.line)
        }
        if let last = tokens.last?.token, last != .newline { add(.newline) }
        for _ in indents.dropFirst() { add(.dedent) }
        add(.end)
        return tokens
    }

    private mutating func readIndentation() throws {
        var width = 0
        var cursor = index
        while cursor < characters.count {
            switch characters[cursor] {
            case " ", "\u{00A0}": width += 1
            case "\t": width += 4
            default:
                index = cursor
                // Une ligne vide ou un commentaire ne change pas le bloc.
                if characters[cursor] == "\n" || characters[cursor] == "#" { return }
                return try apply(width)
            }
            cursor += 1
        }
        index = cursor
    }

    private mutating func apply(_ width: Int) throws {
        if width > indents[indents.count - 1] {
            indents.append(width)
            add(.indent)
        }
        while width < indents[indents.count - 1] {
            indents.removeLast()
            add(.dedent)
        }
        if width != indents[indents.count - 1] {
            throw PythonError(tr("le décalage de cette ligne ne correspond à aucun bloc. Aligne-la avec les autres.", "the indentation of this line matches no block. Line it up with the others."), line: line)
        }
    }

    private static func isDigit(_ c: Character) -> Bool { c >= "0" && c <= "9" }

    private mutating func readWord() throws {
        var word = ""
        while let c = current, c.isLetter || c == "_" || Self.isDigit(c) {
            word.append(c)
            index += 1
        }
        if word == "f" || word == "F", let c = current, c == "\"" || c == "'" || c == "“" || c == "”" {
            add(.formatted(try readString(raw: true)))
        } else if Keywords.supported.contains(word) {
            add(.keyword(word))
        } else if Keywords.unsupported.contains(word) {
            let extra = word == "import" || word == "from" ? tr(" Le robot est déjà là, pas besoin d'importer.", " The robot is already here, no need to import.") : ""
            throw PythonError(tr("« \(word) » n'existe pas dans ce Python.\(extra)", "“\(word)” does not exist in this Python.\(extra)"), line: line)
        } else {
            add(.name(word))
        }
    }

    private mutating func readNumber() throws {
        var text = ""
        var isFloat = false
        while let c = current {
            if Self.isDigit(c) {
                text.append(c)
            } else if c == ".", !isFloat {
                isFloat = true
                text.append(c)
            } else if c != "_" {
                break
            }
            index += 1
        }
        if let c = current, c.isLetter {
            throw PythonError(tr("un nom ne peut pas commencer par un chiffre : « \(text)\(c)… ».", "a name can't start with a digit: “\(text)\(c)…”."), line: line)
        }
        if isFloat, let value = Double(text) {
            add(.float(value))
        } else if let value = Int(text) {
            add(.int(value))
        } else {
            throw PythonError(tr("le nombre « \(text) » n'est pas valide ou est trop grand.", "the number “\(text)” is not valid or is too big."), line: line)
        }
    }

    /// Avec `raw`, les échappements sont gardés pour être lus après le découpage des accolades.
    private mutating func readString(raw: Bool) throws -> String {
        guard let quote = current else { return "" }
        // Les guillemets typographiques du clavier valent des guillemets droits.
        let closers: Set<Character> = "\"“”".contains(quote) ? ["\"", "“", "”"] : ["'", "‘", "’"]
        if peek().map(closers.contains) == true, peek(2).map(closers.contains) == true {
            throw PythonError(tr("les textes sur plusieurs lignes (trois guillemets) n'existent pas dans ce Python.", "texts on several lines (triple quotes) do not exist in this Python."), line: line)
        }
        index += 1
        var text = ""
        while let c = current, c != "\n" {
            index += 1
            if closers.contains(c) { return text }
            if c == "\\", let next = current, next != "\n" {
                index += 1
                text += raw ? "\\\(next)" : Self.unescape(next)
            } else {
                text.append(c)
            }
        }
        throw PythonError(tr("il manque un guillemet à la fin du texte.", "a quote is missing at the end of the text."), line: line)
    }

    static func unescape(_ c: Character) -> String {
        switch c {
        case "n": return "\n"
        case "t": return "\t"
        case "\\", "\"", "'": return String(c)
        default: return "\\\(c)"
        }
    }

    private static let operators = ["**=", "//=", "**", "//", "==", "!=", "<=", ">=", "+=", "-=", "*=", "/=", "%=",
                                    "+", "-", "*", "/", "%", "<", ">", "=", "(", ")", "[", "]", ",", ":", "."]
    private static let pairs: [Character: Character] = [")": "(", "]": "["]

    private mutating func readOperator() throws {
        guard let symbol = Self.operators.first(where: { matches($0) }), let c = current else {
            let c = current ?? " "
            switch c {
            case ";": throw PythonError(tr("écris une seule instruction par ligne, sans « ; ».", "write one instruction per line, without “;”."), line: line)
            case "{", "}": throw PythonError(tr("les accolades n'existent pas dans ce Python. Pour un bloc, décale les lignes.", "curly brackets do not exist in this Python. For a block, indent the lines."), line: line)
            case "!": throw PythonError(tr("pour dire « différent », écris « != ». Pour dire « non », écris « not ».", "to say “different”, write “!=”. To say “not”, write “not”."), line: line)
            default: throw PythonError(tr("le signe « \(c) » n'est pas reconnu.", "the sign “\(c)” is not recognized."), line: line)
            }
        }
        if symbol == "(" || symbol == "[" {
            open.append((c, line))
        } else if let opener = Self.pairs[c] {
            guard open.last?.symbol == opener else {
                throw PythonError(tr("il y a un « \(symbol) » en trop.", "there is an extra “\(symbol)”."), line: line)
            }
            open.removeLast()
        }
        index += symbol.count
        add(.op(symbol))
    }

    private func matches(_ symbol: String) -> Bool {
        var cursor = index
        for c in symbol {
            guard cursor < characters.count, characters[cursor] == c else { return false }
            cursor += 1
        }
        return true
    }
}
