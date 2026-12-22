import Foundation

enum Arithmetic {
    private static let tooBig = PythonError("le nombre est trop grand.")

    static func negate(_ value: PyValue) throws -> PyValue {
        if let x = value.integer {
            let (result, overflow) = 0.subtractingReportingOverflow(x)
            if overflow { throw tooBig }
            return .int(result)
        }
        if let x = value.double { return .float(-x) }
        throw PythonError("« - » ne marche pas avec \(value.typeName).")
    }

    static func apply(_ op: String, _ a: PyValue, _ b: PyValue) throws -> PyValue {
        if let x = a.integer, let y = b.integer { return try integers(op, x, y) }
        if let x = a.double, let y = b.double { return try doubles(op, x, y) }
        switch (op, a, b) {
        case ("+", .string(let x), .string(let y)):
            guard x.utf8.count + y.utf8.count <= PyValue.maximumText else { throw PythonError("le texte est trop long.") }
            return .string(x + y)
        case ("+", .list(let x), .list(let y)):
            return .list(try PySequence(x.items + y.items))
        case ("*", .string(let text), _), ("*", _, .string(let text)):
            guard let times = a.integer ?? b.integer else { break }
            guard times <= 0 || text.utf8.count <= PyValue.maximumText / times else { throw PythonError("le texte est trop long.") }
            return .string(String(repeating: text, count: max(0, times)))
        case ("*", .list(let list), _), ("*", _, .list(let list)):
            guard let times = a.integer ?? b.integer else { break }
            guard times <= 0 || list.items.count <= PySequence.maximumCount / times else {
                throw PythonError("la liste est trop longue.")
            }
            return .list(try PySequence(Array(repeating: list.items, count: max(0, times)).flatMap { $0 }))
        case ("+", .string, _), ("+", _, .string):
            throw PythonError("pour coller un texte et \(notText(a, b).typeName), utilise str(…) ou f\"…\".")
        default:
            break
        }
        throw PythonError("« \(op) » ne marche pas entre \(a.typeName) et \(b.typeName).")
    }

    private static func notText(_ a: PyValue, _ b: PyValue) -> PyValue {
        if case .string = a { return b }
        return a
    }

    private static func checked(_ result: (partialValue: Int, overflow: Bool)) throws -> PyValue {
        if result.overflow { throw tooBig }
        return .int(result.partialValue)
    }

    private static func integers(_ op: String, _ x: Int, _ y: Int) throws -> PyValue {
        switch op {
        case "+": return try checked(x.addingReportingOverflow(y))
        case "-": return try checked(x.subtractingReportingOverflow(y))
        case "*": return try checked(x.multipliedReportingOverflow(by: y))
        case "//", "%":
            guard y != 0 else { throw PythonError("on ne peut pas diviser par zéro.") }
            guard y != -1 else { return op == "%" ? .int(0) : try negate(.int(x)) }
            let remainder = x % y
            let isRoundedUp = remainder != 0 && (remainder < 0) != (y < 0)
            if op == "%" { return .int(isRoundedUp ? remainder + y : remainder) }
            return .int(isRoundedUp ? x / y - 1 : x / y)
        case "**" where y >= 0:
            var result = 1
            var base = x
            var exponent = y
            while exponent > 0 {
                if exponent & 1 == 1 {
                    let (value, overflow) = result.multipliedReportingOverflow(by: base)
                    if overflow { throw tooBig }
                    result = value
                }
                exponent >>= 1
                if exponent > 0 {
                    let (value, overflow) = base.multipliedReportingOverflow(by: base)
                    if overflow { throw tooBig }
                    base = value
                }
            }
            return .int(result)
        default:
            return try doubles(op, Double(x), Double(y))
        }
    }

    private static func doubles(_ op: String, _ x: Double, _ y: Double) throws -> PyValue {
        let result: Double
        switch op {
        case "+": result = x + y
        case "-": result = x - y
        case "*": result = x * y
        case "/", "//", "%":
            guard y != 0 else { throw PythonError("on ne peut pas diviser par zéro.") }
            let quotient = x / y
            result = op == "/" ? quotient : (op == "//" ? quotient.rounded(.down) : x - quotient.rounded(.down) * y)
        case "**": result = pow(x, y)
        default: throw PythonError("« \(op) » n'est pas reconnu.")
        }
        guard result.isFinite else { throw tooBig }
        return .float(result)
    }

    static func compare(_ op: String, _ a: PyValue, _ b: PyValue) throws -> Bool {
        switch op {
        case "==": return PyValue.areEqual(a, b)
        case "!=": return !PyValue.areEqual(a, b)
        case "<": return try PyValue.isLess(a, b)
        case ">": return try PyValue.isLess(b, a)
        case "<=": return try PyValue.isLess(a, b) || PyValue.areEqual(a, b)
        case ">=": return try PyValue.isLess(b, a) || PyValue.areEqual(a, b)
        case "in": return try contains(b, a)
        case "not in": return try !contains(b, a)
        default: throw PythonError("« \(op) » n'est pas reconnu.")
        }
    }

    private static func contains(_ container: PyValue, _ value: PyValue) throws -> Bool {
        switch container {
        case .list(let sequence), .tuple(let sequence):
            return sequence.items.contains { PyValue.areEqual($0, value) }
        case .range(let range):
            return value.integer.map(range.contains) ?? false
        case .string(let text):
            guard case .string(let part) = value else { throw PythonError("cherche un texte dans un texte.") }
            return part.isEmpty || text.contains(part)
        default:
            throw PythonError("« in » ne marche pas avec \(container.typeName).")
        }
    }
}
