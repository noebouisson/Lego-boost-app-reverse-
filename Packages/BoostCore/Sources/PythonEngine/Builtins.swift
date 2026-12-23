import Foundation
import Localization

enum Builtins {
    static func call(_ name: String, _ arguments: [PyValue], items: (PyValue) throws -> [PyValue]) throws -> PyValue {
        func one() throws -> PyValue {
            guard arguments.count == 1 else { throw PythonError(tr("« \(name) » attend une seule valeur.", "“\(name)” needs exactly one value.")) }
            return arguments[0]
        }
        func integer(_ value: PyValue) throws -> Int {
            guard let result = value.integer else {
                throw PythonError(tr("« \(name) » attend des nombres entiers, pas \(value.typeName).", "“\(name)” needs whole numbers, not \(value.typeName)."))
            }
            return result
        }
        switch name {
        case "range":
            guard (1...3).contains(arguments.count) else { throw PythonError(tr("« range » attend 1, 2 ou 3 nombres.", "“range” needs 1, 2 or 3 numbers.")) }
            let numbers = try arguments.map(integer)
            guard numbers.count < 3 || numbers[2] != 0 else { throw PythonError(tr("le pas de « range » ne peut pas être 0.", "the step of “range” can't be 0.")) }
            if numbers.count == 1 { return .range(PyRange(start: 0, stop: numbers[0], step: 1)) }
            return .range(PyRange(start: numbers[0], stop: numbers[1], step: numbers.count == 3 ? numbers[2] : 1))
        case "len":
            let value = try one()
            if case .range(let range) = value { return .int(range.count) }
            if value.double != nil { throw PythonError(tr("un nombre n'a pas de longueur.", "a number has no length.")) }
            return .int(try items(value).count)
        case "str": return .string(try one().text)
        case "bool": return .bool(try one().isTrue)
        case "int":
            let value = try one()
            if case .string(let text) = value {
                guard let result = Int(text.trimmingCharacters(in: .whitespaces)) else {
                    throw PythonError(tr("« \(text) » n'est pas un nombre entier.", "“\(text)” is not a whole number."))
                }
                return .int(result)
            }
            return .int(try whole(value, .towardZero))
        case "float":
            let value = try one()
            if case .string(let text) = value {
                guard let result = Double(text.trimmingCharacters(in: .whitespaces)), result.isFinite else {
                    throw PythonError(tr("« \(text) » n'est pas un nombre.", "“\(text)” is not a number."))
                }
                return .float(result)
            }
            return .float(try number(value))
        case "abs":
            let value = try one()
            return try number(value) < 0 ? try Arithmetic.negate(value) : value
        case "round":
            guard (1...2).contains(arguments.count) else { throw PythonError(tr("« round » attend 1 ou 2 nombres.", "“round” needs 1 or 2 numbers.")) }
            guard arguments.count == 2 else { return .int(try whole(arguments[0], .toNearestOrEven)) }
            let digits = try integer(arguments[1])
            guard (0...10).contains(digits) else { throw PythonError(tr("choisis entre 0 et 10 décimales.", "choose between 0 and 10 decimals.")) }
            let scale = pow(10, Double(digits))
            let result = (try number(arguments[0]) * scale).rounded(.toNearestOrEven) / scale
            return .float(result.isFinite ? result : try number(arguments[0]))
        case "min", "max":
            let values = arguments.count == 1 ? try items(arguments[0]) : arguments
            guard var best = values.first else { throw PythonError(tr("« \(name) » a besoin d'au moins une valeur.", "“\(name)” needs at least one value.")) }
            for value in values.dropFirst() {
                if try name == "min" ? PyValue.isLess(value, best) : PyValue.isLess(best, value) { best = value }
            }
            return best
        case "sum":
            return try items(try one()).reduce(.int(0)) { try Arithmetic.apply("+", $0, $1) }
        case "list": return .list(try PySequence(arguments.isEmpty ? [] : try items(try one())))
        case "sorted": return .list(try PySequence(try items(try one()).sorted(by: PyValue.isLess)))
        case "hasard", "random":
            guard arguments.count == 2 else { throw PythonError(tr("« hasard » attend 2 nombres. Exemple : hasard(1, 6)", "“random” needs 2 numbers. Example: random(1, 6)")) }
            let a = try integer(arguments[0])
            let b = try integer(arguments[1])
            return .int(Int.random(in: min(a, b)...max(a, b)))
        default:
            throw PythonError(tr("je ne connais pas « \(name) ».", "I don't know “\(name)”."))
        }
    }

    private static func number(_ value: PyValue) throws -> Double {
        guard let result = value.double else { throw PythonError(tr("il faut un nombre, pas \(value.typeName).", "this needs a number, not \(value.typeName).")) }
        return result
    }

    private static func whole(_ value: PyValue, _ rule: FloatingPointRoundingRule) throws -> Int {
        if let integer = value.integer { return integer }
        guard let result = Int(exactly: try number(value).rounded(rule)) else { throw PythonError(tr("le nombre est trop grand.", "the number is too big.")) }
        return result
    }
}

/// Fonctions des listes et des textes.
enum Methods {
    static func call(_ name: String, on value: PyValue, _ arguments: [PyValue]) throws -> PyValue {
        func expect(_ counts: ClosedRange<Int>) throws {
            guard counts.contains(arguments.count) else {
                let expected = counts.lowerBound == counts.upperBound ? "\(counts.lowerBound)" : tr("\(counts.lowerBound) ou \(counts.upperBound)", "\(counts.lowerBound) or \(counts.upperBound)")
                throw PythonError(tr("« \(name) » attend \(expected) valeur\(counts.upperBound > 1 ? "s" : ""), et tu en donnes \(arguments.count).",
                                     "“\(name)” needs \(expected) value\(counts.upperBound == 1 ? "" : "s"), and you give \(arguments.count)."))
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
                guard let index = arguments[0].integer else { throw PythonError(tr("le numéro de case doit être un nombre entier.", "the position must be a whole number.")) }
                let count = list.items.count
                try list.insert(arguments[1], at: index < 0 ? max(0, count + max(index, -count)) : min(index, count))
            case "pop":
                try expect(0...1)
                guard !list.items.isEmpty else { throw PythonError(tr("la liste est vide.", "the list is empty.")) }
                let count = list.items.count
                guard let index = arguments.isEmpty ? count - 1 : arguments[0].integer, index >= -count, index < count else {
                    throw PythonError(tr("cette case n'existe pas dans la liste.", "this position is not in the list."))
                }
                return list.remove(at: index < 0 ? index + count : index)
            case "remove", "index":
                try expect(1...1)
                guard let index = list.items.firstIndex(where: { PyValue.areEqual($0, arguments[0]) }) else {
                    throw PythonError(tr("\(arguments[0].representation()) n'est pas dans la liste.", "\(arguments[0].representation()) is not in the list."))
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
                    throw PythonError(tr("« replace » attend deux textes.", "“replace” needs two texts."))
                }
                let result = text.replacingOccurrences(of: old, with: new)
                guard result.utf8.count <= PyValue.maximumText else { throw PythonError(tr("le texte est trop long.", "the text is too long.")) }
                return .string(result)
            default:
                try expect(0...1)
                guard let first = arguments.first else {
                    return .list(try PySequence(text.split(whereSeparator: \.isWhitespace).map { .string(String($0)) }))
                }
                guard case .string(let separator) = first, !separator.isEmpty else {
                    throw PythonError(tr("« split » attend un texte.", "“split” needs a text."))
                }
                return .list(try PySequence(text.components(separatedBy: separator).map { .string($0) }))
            }
        default:
            throw PythonError(tr("« \(name) » n'existe pas pour \(value.typeName).", "“\(name)” does not exist for \(value.typeName)."))
        }
    }
}
