import Foundation
import Localization

/// Morceau de code à insérer d'un toucher. « | » marque la place du curseur.
public struct CodeSnippet: Identifiable, Equatable, Sendable {
    public var label: String
    public var code: String
    /// Vrai pour une ligne entière, faux pour une valeur placée au curseur.
    public var isStatement: Bool

    public var id: String { label }

    public static var all: [CodeSnippet] { [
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
    ] }

    private static func line(_ label: String, _ code: String) -> CodeSnippet {
        CodeSnippet(label: label, code: code, isStatement: true)
    }

    private static func value(_ label: String, _ code: String) -> CodeSnippet {
        CodeSnippet(label: label, code: code, isStatement: false)
    }
}

/// Opérations sur le texte de l'éditeur. Les positions sont en unités UTF-16, comme dans UIKit.
public enum CodeEditing {
    public static let indentWidth = 4

    public struct Edit: Equatable, Sendable {
        /// Partie du texte à remplacer.
        public var range: NSRange
        public var replacement: String
        /// Position du curseur après la modification.
        public var cursor: Int

        public func applied(to text: String) -> String {
            (text as NSString).replacingCharacters(in: range, with: replacement)
        }
    }

    private static func lineRange(_ text: NSString, at location: Int) -> NSRange {
        var start = 0
        var contentsEnd = 0
        text.getLineStart(&start, end: nil, contentsEnd: &contentsEnd, for: NSRange(location: min(location, text.length), length: 0))
        return NSRange(location: start, length: contentsEnd - start)
    }

    private static func indentation(of line: String) -> String { String(line.prefix { $0 == " " }) }

    private static func opensBlock(_ line: String) -> Bool {
        line.trimmingCharacters(in: .whitespaces).hasSuffix(":")
    }

    /// Retour à la ligne qui garde le décalage, et l'augmente après « : ».
    public static func newline(in text: String, selection: NSRange) -> Edit {
        let text = text as NSString
        let line = lineRange(text, at: selection.location)
        let before = text.substring(with: NSRange(location: line.location, length: max(0, min(selection.location, text.length) - line.location)))
        let extra = opensBlock(before) ? String(repeating: " ", count: indentWidth) : ""
        let replacement = "\n" + indentation(of: before) + extra
        return Edit(range: selection, replacement: replacement, cursor: selection.location + replacement.utf16.count)
    }

    /// Touche de tabulation : ajoute un décalage.
    public static func tab(at selection: NSRange) -> Edit {
        Edit(range: selection, replacement: String(repeating: " ", count: indentWidth), cursor: selection.location + indentWidth)
    }

    /// Effacement en début de ligne : enlève un décalage entier. Nil si l'effacement normal convient.
    public static func backspace(in text: String, selection: NSRange) -> Edit? {
        guard selection.length == 0, selection.location > 0 else { return nil }
        let text = text as NSString
        let line = lineRange(text, at: selection.location)
        let column = selection.location - line.location
        guard column > 0, text.substring(with: NSRange(location: line.location, length: column)).allSatisfy({ $0 == " " }) else {
            return nil
        }
        let count = (column - 1) % indentWidth + 1
        return Edit(range: NSRange(location: selection.location - count, length: count), replacement: "",
                    cursor: selection.location - count)
    }

    public static func insert(_ snippet: CodeSnippet, in text: String, selection: NSRange) -> Edit {
        guard snippet.isStatement else { return place(snippet.code, at: selection) }
        let text = text as NSString
        let lineRange = lineRange(text, at: selection.location)
        let line = text.substring(with: lineRange)
        var indent = indentation(of: line)
        let isBlank = line.allSatisfy { $0 == " " }
        if !isBlank, opensBlock(line) { indent += String(repeating: " ", count: indentWidth) }
        // « else » se place un cran moins à droite que le bloc qu'il suit.
        if snippet.code.hasPrefix("else") { indent = String(indent.dropLast(indentWidth)) }
        let code = snippet.code.replacingOccurrences(of: "\n", with: "\n" + indent)
        if isBlank { return place(indent + code, at: lineRange) }
        return place("\n" + indent + code, at: NSRange(location: lineRange.location + lineRange.length, length: 0))
    }

    private static func place(_ code: String, at range: NSRange) -> Edit {
        let parts = code.components(separatedBy: "|")
        return Edit(range: range, replacement: parts.joined(), cursor: range.location + parts[0].utf16.count)
    }

    // MARK: - Coloration

    public enum Highlight: Equatable, Sendable {
        case keyword, builtin, string, number, comment
    }

    /// Couleurs du code. Tolère un programme incomplet, contrairement à l'analyse.
    public static func highlights(in text: String) -> [(range: NSRange, kind: Highlight)] {
        let units = Array(text.utf16)
        var result: [(range: NSRange, kind: Highlight)] = []
        var index = 0

        func character(_ i: Int) -> UInt16 { i < units.count ? units[i] : 0 }
        func isDigit(_ c: UInt16) -> Bool { c >= 48 && c <= 57 }
        // Au-delà de 0xBF : lettres accentuées.
        func isWord(_ c: UInt16) -> Bool {
            isDigit(c) || (c >= 65 && c <= 90) || (c >= 97 && c <= 122) || c == 95 || (c > 0xBF && !(0x2000...0x206F).contains(c))
        }
        func add(_ start: Int, _ kind: Highlight) {
            result.append((NSRange(location: start, length: index - start), kind))
        }
        let newline: UInt16 = 10, hash: UInt16 = 35, quote: UInt16 = 34, apostrophe: UInt16 = 39, backslash: UInt16 = 92

        while index < units.count {
            let start = index
            let c = units[index]
            if c == hash {
                while index < units.count, units[index] != newline { index += 1 }
                add(start, .comment)
            } else if c == quote || c == apostrophe {
                index += 1
                while index < units.count, units[index] != c, units[index] != newline {
                    index += units[index] == backslash && character(index + 1) != newline ? 2 : 1
                }
                index = min(index, units.count)
                if character(index) == c, index < units.count { index += 1 }
                add(start, .string)
            } else if isDigit(c) {
                while isDigit(character(index)) || (character(index) == 46 && isDigit(character(index + 1))) { index += 1 }
                add(start, .number)
            } else if isWord(c) {
                while isWord(character(index)) { index += 1 }
                let word = String(decoding: units[start..<index], as: UTF16.self)
                if Keywords.supported.contains(word) {
                    add(start, .keyword)
                } else if word == PythonLibrary.robotName || PythonLibrary.functions.contains(word)
                            || (start > 0 && units[start - 1] == 46 && PythonLibrary.command(word) != nil) {
                    add(start, .builtin)
                }
            } else {
                index += 1
            }
        }
        return result
    }
}
