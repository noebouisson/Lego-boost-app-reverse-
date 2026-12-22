import Foundation

enum Builtins {
    static func call(_ name: String, _ arguments: [PyValue], items: (PyValue) throws -> [PyValue]) throws -> PyValue {
        func one() throws -> PyValue {
            guard arguments.count == 1 else { throw PythonError("« \(name) » attend une seule valeur.") }
            return arguments[0]
        }
        func integer(_ value: PyValue) throws -> Int {
            guard let result = value.integer else {
                throw PythonError("« \(name) » attend des nombres entiers, pas \(value.typeName).")
            }
            return result
        }
        switch name {
        case "range":
            guard (1...3).contains(arguments.count) else { throw PythonError("« range » attend 1, 2 ou 3 nombres.") }
            let numbers = try arguments.map(integer)
            guard numbers.count < 3 || numbers[2] != 0 else { throw PythonError("le pas de « range » ne peut pas être 0.") }
            if numbers.count == 1 { return .range(PyRange(start: 0, stop: numbers[0], step: 1)) }
            return .range(PyRange(start: numbers[0], stop: numbers[1], step: numbers.count == 3 ? numbers[2] : 1))
        case "len":
            let value = try one()
            if case .range(let range) = value { return .int(range.count) }
            if value.double != nil { throw PythonError("un nombre n'a pas de longueur.") }
            return .int(try items(value).count)
        case "str": return .string(try one().text)
        case "bool": return .bool(try one().isTrue)
        case "int":
            let value = try one()
            if case .string(let text) = value {
                guard let result = Int(text.trimmingCharacters(in: .whitespaces)) else {
                    throw PythonError("« \(text) » n'est pas un nombre entier.")
                }
                return .int(result)
            }
            return .int(try whole(value, .towardZero))
        case "float":
            let value = try one()
            if case .string(let text) = value {
                guard let result = Double(text.trimmingCharacters(in: .whitespaces)), result.isFinite else {
                    throw PythonError("« \(text) » n'est pas un nombre.")
                }
                return .float(result)
            }
            return .float(try number(value))
        case "abs":
            let value = try one()
            return try number(value) < 0 ? try Arithmetic.negate(value) : value
        case "round":
            guard (1...2).contains(arguments.count) else { throw PythonError("« round » attend 1 ou 2 nombres.") }
            guard arguments.count == 2 else { return .int(try whole(arguments[0], .toNearestOrEven)) }
            let digits = try integer(arguments[1])
            guard (0...10).contains(digits) else { throw PythonError("choisis entre 0 et 10 décimales.") }
            let scale = pow(10, Double(digits))
            let result = (try number(arguments[0]) * scale).rounded(.toNearestOrEven) / scale
            return .float(result.isFinite ? result : try number(arguments[0]))
        case "min", "max":
            let values = arguments.count == 1 ? try items(arguments[0]) : arguments
            guard var best = values.first else { throw PythonError("« \(name) » a besoin d'au moins une valeur.") }
            for value in values.dropFirst() {
                if try name == "min" ? PyValue.isLess(value, best) : PyValue.isLess(best, value) { best = value }
            }
            return best
        case "sum":
            return try items(try one()).reduce(.int(0)) { try Arithmetic.apply("+", $0, $1) }
        case "list": return .list(try PySequence(arguments.isEmpty ? [] : try items(try one())))
        case "sorted": return .list(try PySequence(try items(try one()).sorted(by: PyValue.isLess)))
        case "hasard":
            guard arguments.count == 2 else { throw PythonError("« hasard » attend 2 nombres. Exemple : hasard(1, 6)") }
            let a = try integer(arguments[0])
            let b = try integer(arguments[1])
            return .int(Int.random(in: min(a, b)...max(a, b)))
        default:
            throw PythonError("je ne connais pas « \(name) ».")
        }
    }

    private static func number(_ value: PyValue) throws -> Double {
        guard let result = value.double else { throw PythonError("il faut un nombre, pas \(value.typeName).") }
        return result
    }

    private static func whole(_ value: PyValue, _ rule: FloatingPointRoundingRule) throws -> Int {
        if let integer = value.integer { return integer }
        guard let result = Int(exactly: try number(value).rounded(rule)) else { throw PythonError("le nombre est trop grand.") }
        return result
    }
}

/// Fonctions des listes et des textes.
enum Methods {
    static func call(_ name: String, on value: PyValue, _ arguments: [PyValue]) throws -> PyValue {
        func expect(_ counts: ClosedRange<Int>) throws {
            guard counts.contains(arguments.count) else {
                let expected = counts.lowerBound == counts.upperBound ? "\(counts.lowerBound)" : "\(counts.lowerBound) ou \(counts.upperBound)"
                throw PythonError("« \(name) » attend \(expected) valeur\(counts.upperBound > 1 ? "s" : ""), et tu en donnes \(arguments.count).")
            }
        }
        switch value {
        case .list(let list):
            switch name {
            case "append":
                try expect(1...1)
                try list.insert(arguments[0], at: list.items.count)
            case "insert":
                try expect(2...2)
                guard let index = arguments[0].integer else { throw PythonError("le numéro de case doit être un nombre entier.") }
                let count = list.items.count
                try list.insert(arguments[1], at: index < 0 ? max(0, count + max(index, -count)) : min(index, count))
            case "pop":
                try expect(0...1)
                guard !list.items.isEmpty else { throw PythonError("la liste est vide.") }
                let count = list.items.count
                guard let index = arguments.isEmpty ? count - 1 : arguments[0].integer, index >= -count, index < count else {
                    throw PythonError("cette case n'existe pas dans la liste.")
                }
                return list.remove(at: index < 0 ? index + count : index)
            case "remove", "index":
                try expect(1...1)
                guard let index = list.items.firstIndex(where: { PyValue.areEqual($0, arguments[0]) }) else {
                    throw PythonError("\(arguments[0].representation()) n'est pas dans la liste.")
                }
                if name == "index" { return .int(index) }
                _ = list.remove(at: index)
            case "count":
                try expect(1...1)
                return .int(list.items.filter { PyValue.areEqual($0, arguments[0]) }.count)
            case "reverse":
                try expect(0...0)
                list.replaceAll(list.items.reversed())
            default:
                try expect(0...0)
                list.replaceAll(try list.items.sorted(by: PyValue.isLess))
            }
            return .none
        case .string(let text):
            switch name {
            case "upper", "lower":
                try expect(0...0)
                return .string(name == "upper" ? text.uppercased() : text.lowercased())
            case "replace":
                try expect(2...2)
                guard case .string(let old) = arguments[0], case .string(let new) = arguments[1], !old.isEmpty else {
                    throw PythonError("« replace » attend deux textes.")
                }
                let result = text.replacingOccurrences(of: old, with: new)
                guard result.utf8.count <= PyValue.maximumText else { throw PythonError("le texte est trop long.") }
                return .string(result)
            default:
                try expect(0...1)
                guard let first = arguments.first else {
                    return .list(try PySequence(text.split(whereSeparator: \.isWhitespace).map { .string(String($0)) }))
                }
                guard case .string(let separator) = first, !separator.isEmpty else {
                    throw PythonError("« split » attend un texte.")
                }
                return .list(try PySequence(text.components(separatedBy: separator).map { .string($0) }))
            }
        default:
            throw PythonError("« \(name) » n'existe pas pour \(value.typeName).")
        }
    }
}
