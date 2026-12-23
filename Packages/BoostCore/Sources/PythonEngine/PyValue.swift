import Foundation
import Localization

/// Suite de valeurs : liste modifiable, ou n-uplet quand la valeur est `.tuple`.
final class PySequence {
    static let maximumCount = 100_000
    private static let maximumDepth = 100

    private(set) var items: [PyValue]
    /// Niveau d'imbrication, borné pour que rien ne déborde la pile.
    private var depth: Int

    init(_ items: [PyValue]) throws {
        self.items = items
        depth = 1 + (items.map(Self.depth).max() ?? 0)
        try check()
    }

    private static func depth(of value: PyValue) -> Int {
        switch value {
        case .list(let sequence), .tuple(let sequence): return sequence.depth
        default: return 0
        }
    }

    private func check() throws {
        if items.count > Self.maximumCount { throw PythonError(tr("la liste est trop longue.", "the list is too long.")) }
        if depth > Self.maximumDepth { throw PythonError(tr("trop de listes les unes dans les autres.", "too many lists inside each other.")) }
    }

    func set(_ value: PyValue, at index: Int) throws {
        items[index] = value
        depth = max(depth, 1 + Self.depth(of: value))
        try check()
    }

    func insert(_ value: PyValue, at index: Int) throws {
        items.insert(value, at: index)
        depth = max(depth, 1 + Self.depth(of: value))
        try check()
    }

    func remove(at index: Int) -> PyValue { items.remove(at: index) }
    func replaceAll(_ values: [PyValue]) { items = values }
}

struct PyRange: Equatable {
    var start: Int
    var stop: Int
    var step: Int

    var count: Int {
        let distance = step > 0 ? Double(stop) - Double(start) : Double(start) - Double(stop)
        return distance <= 0 ? 0 : Int(min(1e18, (distance / Double(step.magnitude)).rounded(.up)))
    }

    /// `index` doit être inférieur à `count`.
    func value(at index: Int) -> Int { start &+ index &* step }

    func contains(_ value: Int) -> Bool {
        guard step > 0 ? (value >= start && value < stop) : (value <= start && value > stop) else { return false }
        let (offset, overflow) = value.subtractingReportingOverflow(start)
        return !overflow && offset % step == 0
    }
}

enum PyValue {
    case none
    case bool(Bool)
    case int(Int)
    case float(Double)
    case string(String)
    case list(PySequence)
    case tuple(PySequence)
    case range(PyRange)
    case function(FunctionDefinition)
    case builtin(String)
    case robot
    indirect case method(PyValue, String)

    static let maximumText = 1_000_000

    var typeName: String {
        switch self {
        case .none: return tr("rien (None)", "nothing (None)")
        case .bool: return tr("vrai/faux", "true/false")
        case .int, .float: return tr("un nombre", "a number")
        case .string: return tr("un texte", "a text")
        case .list: return tr("une liste", "a list")
        case .tuple: return tr("un groupe de valeurs", "a group of values")
        case .range: return tr("un range", "a range")
        case .function, .builtin, .method: return tr("une fonction", "a function")
        case .robot: return tr("le robot", "the robot")
        }
    }

    var isTrue: Bool {
        switch self {
        case .none: return false
        case .bool(let value): return value
        case .int(let value): return value != 0
        case .float(let value): return value != 0
        case .string(let value): return !value.isEmpty
        case .list(let sequence), .tuple(let sequence): return !sequence.items.isEmpty
        case .range(let range): return range.count > 0
        case .function, .builtin, .method, .robot: return true
        }
    }

    /// Vaut aussi pour vrai (1) et faux (0), comme en Python.
    var integer: Int? {
        switch self {
        case .int(let value): return value
        case .bool(let value): return value ? 1 : 0
        default: return nil
        }
    }

    var double: Double? {
        if case .float(let value) = self { return value }
        return integer.map(Double.init)
    }

    /// Texte affiché par `print`.
    var text: String {
        if case .string(let value) = self { return value }
        return representation()
    }

    /// Texte tel qu'il s'écrirait dans le code.
    func representation(depth: Int = 0) -> String {
        switch self {
        case .none: return "None"
        case .bool(let value): return value ? "True" : "False"
        case .int(let value): return String(value)
        case .float(let value): return String(value)
        case .string(let value): return "'" + value.replacingOccurrences(of: "\n", with: "\\n") + "'"
        case .list(let sequence): return "[" + Self.join(sequence.items, depth) + "]"
        case .tuple(let sequence):
            return "(" + Self.join(sequence.items, depth) + (sequence.items.count == 1 ? ",)" : ")")
        case .range(let range):
            return range.step == 1 ? "range(\(range.start), \(range.stop))" : "range(\(range.start), \(range.stop), \(range.step))"
        case .function(let definition): return tr("<fonction \(definition.name)>", "<function \(definition.name)>")
        case .builtin(let name), .method(_, let name): return tr("<fonction \(name)>", "<function \(name)>")
        case .robot: return "<robot>"
        }
    }

    /// Une liste peut se contenir elle-même : on s'arrête après quelques niveaux.
    private static func join(_ items: [PyValue], _ depth: Int) -> String {
        guard depth < 6 else { return "…" }
        var parts = items.prefix(1000).map { $0.representation(depth: depth + 1) }
        if items.count > 1000 { parts.append("…") }
        return parts.joined(separator: ", ")
    }

    static func areEqual(_ a: PyValue, _ b: PyValue, depth: Int = 0) -> Bool {
        if let x = a.integer, let y = b.integer { return x == y }
        if let x = a.double, let y = b.double { return x == y }
        switch (a, b) {
        case (.none, .none), (.robot, .robot): return true
        case (.string(let x), .string(let y)): return x == y
        case (.list(let x), .list(let y)), (.tuple(let x), .tuple(let y)):
            if x === y { return true }
            guard depth < 20, x.items.count == y.items.count else { return false }
            return zip(x.items, y.items).allSatisfy { areEqual($0, $1, depth: depth + 1) }
        case (.range(let x), .range(let y)): return x == y
        case (.function(let x), .function(let y)): return x === y
        default: return false
        }
    }

    /// Compare deux nombres ou deux textes.
    static func isLess(_ a: PyValue, _ b: PyValue) throws -> Bool {
        if let x = a.integer, let y = b.integer { return x < y }
        if let x = a.double, let y = b.double { return x < y }
        if case .string(let x) = a, case .string(let y) = b { return x < y }
        throw PythonError(tr("on ne peut pas comparer \(a.typeName) avec \(b.typeName).", "you can't compare \(a.typeName) with \(b.typeName)."))
    }
}
