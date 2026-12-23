import Foundation
import Localization

/// Construit l'arbre du programme à partir des mots.
struct Parser {
    private let tokens: [LocatedToken]
    private var index = 0
    private var depth = 0
    private var loopDepth = 0
    private var functionDepth = 0

    /// Au-delà, l'analyse récursive risquerait de déborder la pile.
    private static let maximumDepth = 60

    static func parse(_ source: String) throws -> [Statement] {
        var parser = Parser(tokens: try Lexer.tokenize(source))
        var program: [Statement] = []
        while parser.token != .end {
            program.append(try parser.statement())
        }
        return program
    }

    private init(tokens: [LocatedToken]) { self.tokens = tokens }

    // MARK: - Lecture

    private var token: Token { tokens[index].token }
    private var line: Int { tokens[index].line }
    /// Ligne du dernier mot lu : là où il manque quelque chose.
    private var previousLine: Int { index > 0 ? tokens[index - 1].line : line }

    private mutating func advance() { if index < tokens.count - 1 { index += 1 } }

    private mutating func accept(_ wanted: Token) -> Bool {
        guard token == wanted else { return false }
        advance()
        return true
    }

    private mutating func nested<T>(_ body: (inout Parser) throws -> T) throws -> T {
        depth += 1
        defer { depth -= 1 }
        guard depth <= Self.maximumDepth else {
            throw PythonError(tr("trop de choses imbriquées. Découpe en plusieurs lignes.", "too many things inside each other. Split it into several lines."), line: line)
        }
        return try body(&self)
    }

    private func describe(_ token: Token) -> String {
        switch token {
        case .name(let text), .keyword(let text), .op(let text): return tr("« \(text) »", "“\(text)”")
        case .int(let value): return tr("« \(value) »", "“\(value)”")
        case .float(let value): return tr("« \(value) »", "“\(value)”")
        case .string(let text), .formatted(let text): return tr("« \"\(text)\" »", "“\"\(text)\"”")
        case .newline, .end: return tr("la fin de la ligne", "the end of the line")
        case .indent, .dedent: return tr("un décalage", "an indentation")
        }
    }

    private mutating func name(after what: String) throws -> String {
        guard case .name(let name) = token else {
            if case .keyword(let word) = token {
                throw PythonError(tr("« \(word) » est un mot réservé, choisis un autre nom.", "“\(word)” is a reserved word, choose another name."), line: line)
            }
            throw PythonError(tr("il manque un nom après « \(what) ».", "a name is missing after “\(what)”."), line: previousLine)
        }
        advance()
        return name
    }

    // MARK: - Instructions

    private mutating func statement() throws -> Statement {
        let start = line
        switch token {
        case .indent:
            throw PythonError(tr("cette ligne est trop décalée vers la droite.", "this line is indented too far to the right."), line: start)
        case .keyword("if"):
            return Statement(line: start, kind: try conditional())
        case .keyword("while"):
            advance()
            let condition = try self.condition()
            return Statement(line: start, kind: .whileLoop(condition, try loopBody(after: "while")))
        case .keyword("for"):
            advance()
            let target = try loopTarget()
            guard accept(.keyword("in")) else {
                throw PythonError(tr("il manque « in ». Exemple : for i in range(3):", "“in” is missing. Example: for i in range(3):"), line: previousLine)
            }
            let items = try expressionList()
            return Statement(line: start, kind: .forLoop(target: target, items, try loopBody(after: "for")))
        case .keyword("def"):
            return Statement(line: start, kind: try function())
        case .keyword("elif"), .keyword("else"):
            throw PythonError(tr("ce \(describe(token)) n'a pas de « if » juste au-dessus, au même niveau.", "this \(describe(token)) has no “if” just above, at the same level."), line: start)
        default:
            let kind = try simpleStatement()
            try endOfLine()
            return Statement(line: start, kind: kind)
        }
    }

    private mutating func endOfLine() throws {
        if accept(.newline) { return }
        if case .keyword(let word) = token, ["for", "while", "if", "def"].contains(word) {
            throw PythonError(tr("« \(word) » doit commencer une nouvelle ligne.", "“\(word)” must start a new line."), line: line)
        }
        if token == .op("=") { throw PythonError(tr("on ne peut donner une valeur qu'à une variable.", "you can only give a value to a variable."), line: line) }
        if token == .op(":") { throw PythonError(tr("ce « : » n'a rien à faire ici.", "this “:” does not belong here."), line: line) }
        throw PythonError(tr("je ne comprends pas \(describe(token)) à cet endroit.", "I don't understand \(describe(token)) here."), line: line)
    }

    private mutating func simpleStatement() throws -> Statement.Kind {
        switch token {
        case .keyword("pass"):
            advance()
            return .pass
        case .keyword("break"), .keyword("continue"):
            guard loopDepth > 0 else {
                throw PythonError(tr("\(describe(token)) ne marche que dans une boucle.", "\(describe(token)) only works inside a loop."), line: line)
            }
            let isBreak = token == .keyword("break")
            advance()
            return isBreak ? .breakLoop : .continueLoop
        case .keyword("return"):
            guard functionDepth > 0 else {
                throw PythonError(tr("« return » ne marche que dans une fonction.", "“return” only works inside a function."), line: line)
            }
            advance()
            return .returnValue(token == .newline ? nil : try expressionList())
        case .keyword("global"):
            advance()
            var names = [try name(after: "global")]
            while accept(.op(",")) { names.append(try name(after: ",")) }
            return .global(names)
        default:
            break
        }
        let target = try expressionList()
        if token == .op("=") {
            try checkTarget(target)
            advance()
            let value = try expressionList()
            return .assign(target: target, value: value)
        }
        if case .op(let symbol) = token, symbol.count >= 2, symbol.hasSuffix("="),
           !["==", "!=", "<=", ">="].contains(symbol) {
            if case .tuple = target { throw PythonError(tr("« \(symbol) » ne marche qu'avec une seule variable.", "“\(symbol)” only works with a single variable."), line: line) }
            try checkTarget(target)
            advance()
            return .augmented(target: target, op: String(symbol.dropLast()), value: try expressionList())
        }
        return .expression(target)
    }

    private func checkTarget(_ target: Expression) throws {
        switch target {
        case .name, .index: return
        case .tuple(let items): try items.forEach(checkTarget)
        default: throw PythonError(tr("on ne peut donner une valeur qu'à une variable.", "you can only give a value to a variable."), line: line)
        }
    }

    private mutating func condition() throws -> Expression {
        let result = try expression()
        if token == .op("=") {
            throw PythonError(tr("pour comparer, écris « == » (deux fois égal).", "to compare, write “==” (two equal signs)."), line: line)
        }
        return result
    }

    private mutating func conditional() throws -> Statement.Kind {
        var branches: [(condition: Expression, line: Int, body: [Statement])] = []
        repeat {
            let start = line
            advance()
            let test = try condition()
            branches.append((test, start, try block(after: branches.isEmpty ? "if" : "elif")))
        } while token == .keyword("elif")
        guard accept(.keyword("else")) else { return .conditional(branches, otherwise: []) }
        if token == .keyword("if") {
            throw PythonError(tr("pour « sinon si », écris « elif ».", "for “else if”, write “elif”."), line: line)
        }
        return .conditional(branches, otherwise: try block(after: "else"))
    }

    private mutating func loopTarget() throws -> Expression {
        var names = [Expression.name(try name(after: "for"))]
        while accept(.op(",")) { names.append(.name(try name(after: ","))) }
        return names.count == 1 ? names[0] : .tuple(names)
    }

    private mutating func loopBody(after word: String) throws -> [Statement] {
        loopDepth += 1
        defer { loopDepth -= 1 }
        return try block(after: word)
    }

    private mutating func function() throws -> Statement.Kind {
        advance()
        let functionName = try name(after: "def")
        guard accept(.op("(")) else {
            throw PythonError(tr("il manque les parenthèses. Exemple : def \(functionName)():", "the brackets are missing. Example: def \(functionName)():"), line: previousLine)
        }
        var parameters: [(name: String, defaultValue: Expression?)] = []
        while token != .op(")") {
            let parameter = try name(after: "(")
            guard !parameters.contains(where: { $0.name == parameter }) else {
                throw PythonError(tr("le nom « \(parameter) » est utilisé deux fois.", "the name “\(parameter)” is used twice."), line: line)
            }
            var defaultValue: Expression?
            if accept(.op("=")) {
                defaultValue = try expression()
            } else if parameters.last?.defaultValue != nil {
                throw PythonError(tr("« \(parameter) » doit avoir une valeur par défaut, comme celui d'avant.", "“\(parameter)” must have a default value, like the one before."), line: line)
            }
            parameters.append((parameter, defaultValue))
            guard accept(.op(",")) else { break }
        }
        guard accept(.op(")")) else { throw PythonError(tr("il manque « ) ».", "“)” is missing."), line: previousLine) }
        // Une boucle autour de la fonction ne compte pas à l'intérieur.
        let outerLoops = loopDepth
        loopDepth = 0
        functionDepth += 1
        defer {
            loopDepth = outerLoops
            functionDepth -= 1
        }
        let body = try block(after: "def")
        return .function(FunctionDefinition(name: functionName, parameters: parameters, body: body))
    }

    private mutating func block(after word: String) throws -> [Statement] {
        guard accept(.op(":")) else {
            throw PythonError(tr("il manque « : » à la fin de la ligne du « \(word) ».", "“:” is missing at the end of the “\(word)” line."), line: previousLine)
        }
        return try nested { parser in
            guard parser.accept(.newline) else {
                // Bloc sur la même ligne : if x: robot.stop()
                let start = parser.line
                let kind = try parser.simpleStatement()
                try parser.endOfLine()
                return [Statement(line: start, kind: kind)]
            }
            guard parser.accept(.indent) else {
                throw PythonError(tr("décale la ligne après le « \(word) » avec 4 espaces.", "indent the line after the “\(word)” with 4 spaces."),
                                  line: parser.token == .end ? parser.previousLine : parser.line)
            }
            var body: [Statement] = []
            while !parser.accept(.dedent) { body.append(try parser.statement()) }
            return body
        }
    }

    // MARK: - Expressions

    /// Une valeur, ou plusieurs séparées par des virgules.
    private mutating func expressionList() throws -> Expression {
        let first = try expression()
        guard token == .op(",") else { return first }
        var items = [first]
        while accept(.op(",")) {
            if token == .newline || token == .op("=") || token == .op(")") { break }
            items.append(try expression())
        }
        return .tuple(items)
    }

    private mutating func expression() throws -> Expression {
        try nested { parser in
            let value = try parser.orExpression()
            guard parser.accept(.keyword("if")) else { return value }
            let condition = try parser.orExpression()
            guard parser.accept(.keyword("else")) else {
                throw PythonError(tr("il manque « else » après ce « if ».", "“else” is missing after this “if”."), line: parser.previousLine)
            }
            return .ternary(condition: condition, then: value, otherwise: try parser.expression())
        }
    }

    private mutating func orExpression() throws -> Expression {
        var left = try andExpression()
        while accept(.keyword("or")) { left = .or(left, try andExpression()) }
        return left
    }

    private mutating func andExpression() throws -> Expression {
        var left = try notExpression()
        while accept(.keyword("and")) { left = .and(left, try notExpression()) }
        return left
    }

    private mutating func notExpression() throws -> Expression {
        guard accept(.keyword("not")) else { return try comparison() }
        return .not(try nested { try $0.notExpression() })
    }

    private mutating func comparison() throws -> Expression {
        let left = try sum()
        var chain: [(op: String, right: Expression)] = []
        while let op = comparisonOperator() { chain.append((op, try sum())) }
        return chain.isEmpty ? left : .comparison(left, chain)
    }

    private mutating func comparisonOperator() -> String? {
        switch token {
        case .op(let symbol) where ["==", "!=", "<", ">", "<=", ">="].contains(symbol):
            advance()
            return symbol
        case .keyword("in"):
            advance()
            return "in"
        case .keyword("is"):
            advance()
            return accept(.keyword("not")) ? "!=" : "=="
        case .keyword("not") where tokens[index + 1].token == .keyword("in"):
            advance()
            advance()
            return "not in"
        default:
            return nil
        }
    }

    private mutating func sum() throws -> Expression {
        try leftAssociative(["+", "-"]) { try $0.product() }
    }

    private mutating func product() throws -> Expression {
        try leftAssociative(["*", "/", "//", "%"]) { try $0.unary() }
    }

    private mutating func leftAssociative(_ symbols: Set<String>,
                                          _ operand: (inout Parser) throws -> Expression) throws -> Expression {
        var left = try operand(&self)
        var length = 0
        while case .op(let symbol) = token, symbols.contains(symbol) {
            length += 1
            guard length <= 200 else { throw PythonError(tr("calcul trop long. Découpe-le en plusieurs lignes.", "this calculation is too long. Split it into several lines."), line: line) }
            advance()
            left = .binary(symbol, left, try operand(&self))
        }
        return left
    }

    private mutating func unary() throws -> Expression {
        if accept(.op("-")) { return .negate(try nested { try $0.unary() }) }
        if accept(.op("+")) { return try nested { try $0.unary() } }
        let base = try postfix()
        guard accept(.op("**")) else { return base }
        return .binary("**", base, try nested { try $0.unary() })
    }

    private mutating func postfix() throws -> Expression {
        var value = try atom()
        while true {
            if accept(.op("(")) {
                value = try call(value)
            } else if accept(.op(".")) {
                value = .attribute(value, try name(after: "."))
            } else if accept(.op("[")) {
                value = try subscripted(value)
            } else {
                return value
            }
        }
    }

    private mutating func call(_ function: Expression) throws -> Expression {
        var arguments: [Expression] = []
        var named: [(name: String, value: Expression)] = []
        while token != .op(")") {
            if case .name(let name) = token, tokens[index + 1].token == .op("=") {
                advance()
                advance()
                named.append((name, try expression()))
            } else {
                guard named.isEmpty else {
                    throw PythonError(tr("mets les valeurs sans nom avant celles avec un nom.", "put the values without a name before those with a name."), line: line)
                }
                arguments.append(try expression())
            }
            if token == .keyword("for") { throw comprehensionError() }
            guard accept(.op(",")) else { break }
        }
        guard accept(.op(")")) else {
            throw PythonError(tr("il manque une virgule ou « ) » avant \(describe(token)).", "a comma or “)” is missing before \(describe(token))."), line: line)
        }
        return .call(function, arguments, named)
    }

    private mutating func subscripted(_ value: Expression) throws -> Expression {
        var from: Expression?
        if token != .op(":") { from = try expression() }
        if accept(.op(":")) {
            let to = token == .op("]") ? nil : try expression()
            guard accept(.op("]")) else { throw PythonError(tr("il manque « ] ».", "“]” is missing."), line: previousLine) }
            return .slice(value, from: from, to: to)
        }
        guard let from, accept(.op("]")) else { throw PythonError(tr("il manque « ] ».", "“]” is missing."), line: previousLine) }
        return .index(value, from)
    }

    private func comprehensionError() -> PythonError {
        PythonError(tr("ce Python ne connaît pas « for » dans une liste. Écris une boucle sur plusieurs lignes.", "this Python does not know “for” inside a list. Write a loop on several lines."), line: line)
    }

    private mutating func atom() throws -> Expression {
        let start = line
        let first = token
        switch first {
        case .int(let value): advance(); return .constant(.int(value))
        case .float(let value): advance(); return .constant(.float(value))
        case .name(let name): advance(); return .name(name)
        case .formatted(let raw): advance(); return try nested { _ in try Self.formatted(raw, line: start) }
        case .string(let text):
            advance()
            var whole = text
            while case .string(let more) = token {
                whole += more
                advance()
            }
            return .constant(.string(whole))
        case .keyword("True"): advance(); return .constant(.bool(true))
        case .keyword("False"): advance(); return .constant(.bool(false))
        case .keyword("None"): advance(); return .constant(.none)
        case .op("("):
            advance()
            if accept(.op(")")) { return .tuple([]) }
            let value = try expressionList()
            if token == .keyword("for") { throw comprehensionError() }
            guard accept(.op(")")) else {
                throw PythonError(tr("il manque « ) » avant \(describe(token)).", "“)” is missing before \(describe(token))."), line: line)
            }
            return value
        case .op("["):
            advance()
            var items: [Expression] = []
            while token != .op("]") {
                items.append(try expression())
                if token == .keyword("for") { throw comprehensionError() }
                guard accept(.op(",")) else { break }
            }
            guard accept(.op("]")) else {
                throw PythonError(tr("il manque une virgule ou « ] » avant \(describe(token)).", "a comma or “]” is missing before \(describe(token))."), line: line)
            }
            return .list(items)
        case .newline, .end:
            throw PythonError(tr("la ligne n'est pas finie, il manque une valeur.", "the line is not finished, a value is missing."), line: previousLine)
        default:
            throw PythonError(tr("je ne comprends pas \(describe(first)) à cet endroit.", "I don't understand \(describe(first)) here."), line: start)
        }
    }

    /// Découpe le contenu d'un texte f"…" : {valeur} et {valeur:.2f}.
    private static func formatted(_ raw: String, line: Int) throws -> Expression {
        var parts: [Expression.FormatPart] = []
        var text = ""
        let characters = Array(raw)
        var index = 0
        while index < characters.count {
            let c = characters[index]
            let next = index + 1 < characters.count ? characters[index + 1] : nil
            if c == "\\", let next {
                text += Lexer.unescape(next)
                index += 2
            } else if (c == "{" || c == "}"), next == c {
                text.append(c)
                index += 2
            } else if c == "}" {
                throw PythonError(tr("il y a un « } » en trop dans le texte.", "there is an extra “}” in the text."), line: line)
            } else if c == "{" {
                guard let end = characters[index...].firstIndex(of: "}") else {
                    throw PythonError(tr("il manque « } » dans le texte.", "“}” is missing in the text."), line: line)
                }
                var code = String(characters[(index + 1)..<end])
                var decimals: Int?
                if let colon = code.lastIndex(of: ":"), !code[colon...].contains("]") {
                    let format = code[code.index(after: colon)...]
                    guard format.hasPrefix("."), format.hasSuffix("f"),
                          let digits = Int(format.dropFirst().dropLast()), (0...10).contains(digits) else {
                        throw PythonError(tr("format inconnu « \(format) ». Exemple : {x:.2f}", "unknown format “\(format)”. Example: {x:.2f}"), line: line)
                    }
                    decimals = digits
                    code = String(code[..<colon])
                }
                guard !code.trimmingCharacters(in: .whitespaces).isEmpty else {
                    throw PythonError(tr("il manque une valeur entre « { » et « } ».", "a value is missing between “{” and “}”."), line: line)
                }
                if !text.isEmpty { parts.append(.text(text)) }
                text = ""
                var parser = Parser(tokens: try Lexer.tokenize(code.trimmingCharacters(in: .whitespaces), firstLine: line))
                let value = try parser.expression()
                guard parser.token == .newline else {
                    throw PythonError(tr("je ne comprends pas « {\(code)} ».", "I don't understand “{\(code)}”."), line: line)
                }
                parts.append(.value(value, decimals: decimals))
                index = end + 1
            } else {
                text.append(c)
                index += 1
            }
        }
        if !text.isEmpty { parts.append(.text(text)) }
        return .formatted(parts)
    }
}
