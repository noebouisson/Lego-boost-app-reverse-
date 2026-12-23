import BlockEngine
import Foundation
import Localization

/// Exécute un programme en parcourant son arbre. Utilisée par une seule tâche à la fois.
final class PythonMachine {

    private enum Flow {
        case normal, breakLoop, continueLoop
        case returned(PyValue)
    }

    /// Variables d'une fonction en cours, ou du programme si `definition` est nil.
    private final class Scope {
        let definition: FunctionDefinition?
        var values: [String: PyValue] = [:]
        init(_ definition: FunctionDefinition?) { self.definition = definition }
    }

    private static let maximumCalls = 200
    /// Durée de calcul continu avant de rendre la main au reste de l'app.
    private static let slice: TimeInterval = 0.005

    private let robot: RobotCommands
    private let onPrint: (String) -> Void
    /// Appelé juste avant une action qui prend du temps.
    private let onWait: () -> Void
    private(set) var line = 0

    private let globals = Scope(nil)
    private var calls = 0
    private var sliceStart = ProcessInfo.processInfo.systemUptime

    init(device: RobotDevice, onPrint: @escaping (String) -> Void, onWait: @escaping () -> Void) {
        robot = RobotCommands(device: device)
        self.onPrint = onPrint
        self.onWait = onWait
    }

    func run(_ program: [Statement]) async throws {
        await robot.prepare()
        do {
            _ = try await execute(program, globals)
        } catch var error as PythonError {
            if error.line == nil { error.line = line }
            throw error
        }
    }

    // MARK: - Instructions

    private func execute(_ body: [Statement], _ scope: Scope) async throws -> Flow {
        for statement in body {
            let flow = try await execute(statement, scope)
            if case .normal = flow { continue }
            return flow
        }
        return .normal
    }

    /// Vérifie l'arrêt demandé, et fait une courte pause si le calcul dure.
    private func breathe() async throws {
        try Task.checkCancellation()
        if ProcessInfo.processInfo.systemUptime - sliceStart > Self.slice {
            try await Task.sleep(nanoseconds: 500_000)
            sliceStart = ProcessInfo.processInfo.systemUptime
        }
    }

    private func execute(_ statement: Statement, _ scope: Scope) async throws -> Flow {
        line = statement.line
        try await breathe()
        switch statement.kind {
        case .expression(let expression):
            switch try await evaluate(expression, scope) {
            case .method(_, let name), .builtin(let name):
                throw PythonError(tr("ajoute des parenthèses pour lancer « \(name)() ».", "add brackets to run “\(name)()”."))
            case .function(let definition):
                throw PythonError(tr("ajoute des parenthèses pour lancer « \(definition.name)() ».", "add brackets to run “\(definition.name)()”."))
            default:
                return .normal
            }

        case .assign(let target, let value):
            try await assign(try await evaluate(value, scope), to: target, scope)

        case .augmented(let target, let op, let value):
            let current = try await evaluate(target, scope)
            let operand = try await evaluate(value, scope)
            try await assign(try Arithmetic.apply(op, current, operand), to: target, scope)

        case .conditional(let branches, let otherwise):
            for branch in branches {
                line = branch.line
                if try await evaluate(branch.condition, scope).isTrue { return try await execute(branch.body, scope) }
            }
            return try await execute(otherwise, scope)

        case .whileLoop(let condition, let body):
            while true {
                line = statement.line
                try await breathe()
                guard try await evaluate(condition, scope).isTrue else { return .normal }
                switch try await execute(body, scope) {
                case .normal, .continueLoop: break
                case .breakLoop: return .normal
                case .returned(let value): return .returned(value)
                }
            }

        case .forLoop(let target, let iterable, let body):
            let items = try await evaluate(iterable, scope)
            var index = 0
            while let item = try Self.item(of: items, at: index) {
                index += 1
                line = statement.line
                try await breathe()
                try await assign(item, to: target, scope)
                switch try await execute(body, scope) {
                case .normal, .continueLoop: break
                case .breakLoop: return .normal
                case .returned(let value): return .returned(value)
                }
            }

        case .function(let definition):
            try store(.function(definition), as: definition.name, scope)
        case .returnValue(let expression):
            guard let expression else { return .returned(.none) }
            return .returned(try await evaluate(expression, scope))
        case .breakLoop: return .breakLoop
        case .continueLoop: return .continueLoop
        case .pass, .global: break
        }
        return .normal
    }

    /// Élément numéro `index` d'une boucle, nil à la fin.
    private static func item(of value: PyValue, at index: Int) throws -> PyValue? {
        switch value {
        case .list(let sequence), .tuple(let sequence):
            return index < sequence.items.count ? sequence.items[index] : nil
        case .range(let range):
            return index < range.count ? .int(range.value(at: index)) : nil
        case .string(let text):
            return text.index(text.startIndex, offsetBy: index, limitedBy: text.endIndex)
                .flatMap { $0 < text.endIndex ? .string(String(text[$0])) : nil }
        case .int:
            throw PythonError(tr("on ne peut pas répéter un nombre. Écris range(…) autour.", "you can't loop over a number. Write range(…) around it."))
        default:
            throw PythonError(tr("on ne peut pas parcourir \(value.typeName).", "you can't loop over \(value.typeName)."))
        }
    }

    // MARK: - Variables

    private func store(_ value: PyValue, as name: String, _ scope: Scope) throws {
        if name == PythonLibrary.robotName {
            throw PythonError(tr("« robot » est déjà pris, choisis un autre nom.", "“robot” is already taken, choose another name."))
        }
        if let definition = scope.definition, definition.locals.contains(name) {
            scope.values[name] = value
        } else {
            globals.values[name] = value
        }
    }

    private func lookUp(_ name: String, _ scope: Scope) throws -> PyValue {
        if let definition = scope.definition, definition.locals.contains(name) {
            if let value = scope.values[name] { return value }
            if globals.values[name] != nil {
                throw PythonError(tr("pour changer « \(name) » dans la fonction, ajoute « global \(name) » au début.", "to change “\(name)” in the function, add “global \(name)” at the start."))
            }
            throw PythonError(tr("« \(name) » n'a pas encore de valeur.", "“\(name)” has no value yet."))
        }
        if let value = globals.values[name] { return value }
        if name == PythonLibrary.robotName { return .robot }
        if PythonLibrary.functions.contains(name) { return .builtin(name) }
        if name == "input" { throw PythonError(tr("« input » n'existe pas ici. Utilise le bouton du robot.", "“input” does not exist here. Use the robot's button.")) }
        if PythonLibrary.command(name) != nil {
            throw PythonError(tr("écris « robot.\(name) » pour parler au robot.", "write “robot.\(name)” to talk to the robot."))
        }
        let known = Array(globals.values.keys) + Array(scope.values.keys) + PythonLibrary.functions
            + [PythonLibrary.robotName, "True", "False", "None"]
        throw PythonError(tr("je ne connais pas « \(name) ».", "I don't know “\(name)”.") + Suggestion.hint(for: name, among: known))
    }

    private func assign(_ value: PyValue, to target: Expression, _ scope: Scope) async throws {
        switch target {
        case .name(let name):
            try store(value, as: name, scope)
        case .tuple(let targets):
            let items = try Self.items(of: value)
            guard items.count == targets.count else {
                throw PythonError(tr("il y a \(targets.count) variables mais \(items.count) valeurs.", "there are \(targets.count) variables but \(items.count) values."))
            }
            for (target, item) in zip(targets, items) { try await assign(item, to: target, scope) }
        case .index(let container, let index):
            guard case .list(let list) = try await evaluate(container, scope) else {
                throw PythonError(tr("on ne peut changer une case que dans une liste.", "you can only change a position in a list."))
            }
            let position = try Self.position(try await evaluate(index, scope), count: list.items.count)
            try list.set(value, at: position)
        default:
            throw PythonError(tr("on ne peut donner une valeur qu'à une variable.", "you can only give a value to a variable."))
        }
    }

    private static func items(of value: PyValue) throws -> [PyValue] {
        switch value {
        case .list(let sequence), .tuple(let sequence): return sequence.items
        case .string(let text): return text.map { .string(String($0)) }
        case .range(let range):
            guard range.count <= PySequence.maximumCount else { throw PythonError(tr("la liste est trop longue.", "the list is too long.")) }
            return (0..<range.count).map { .int(range.value(at: $0)) }
        default: throw PythonError(tr("il faut une liste, pas \(value.typeName).", "this needs a list, not \(value.typeName)."))
        }
    }

    private static func position(_ value: PyValue, count: Int) throws -> Int {
        guard let index = value.integer else { throw PythonError(tr("le numéro de case doit être un nombre entier.", "the position must be a whole number.")) }
        guard index >= -count, index < count else {
            throw PythonError(tr("la case \(index) n'existe pas : il y a \(plural(count, "élément")), et on compte à partir de 0.",
                                 "position \(index) does not exist: there are \(plural(count, "item")), and we count from 0."))
        }
        return index < 0 ? index + count : index
    }

    // MARK: - Expressions

    private func evaluate(_ expression: Expression, _ scope: Scope) async throws -> PyValue {
        switch expression {
        case .constant(let value): return value
        case .name(let name): return try lookUp(name, scope)
        case .formatted(let parts):
            var text = ""
            for part in parts {
                switch part {
                case .text(let piece): text += piece
                case .value(let expression, let decimals):
                    let value = try await evaluate(expression, scope)
                    if let decimals {
                        guard let number = value.double else {
                            throw PythonError(tr("ce format ne marche qu'avec un nombre, pas \(value.typeName).", "this format only works with a number, not \(value.typeName)."))
                        }
                        text += String(format: "%.\(decimals)f", number)
                    } else {
                        text += value.text
                    }
                }
            }
            guard text.utf8.count <= PyValue.maximumText else { throw PythonError(tr("le texte est trop long.", "the text is too long.")) }
            return .string(text)
        case .list(let items): return .list(try PySequence(try await evaluate(items, scope)))
        case .tuple(let items): return .tuple(try PySequence(try await evaluate(items, scope)))
        case .negate(let value): return try Arithmetic.negate(try await evaluate(value, scope))
        case .not(let value): return .bool(!(try await evaluate(value, scope).isTrue))
        case .binary(let op, let left, let right):
            let a = try await evaluate(left, scope)
            return try Arithmetic.apply(op, a, try await evaluate(right, scope))
        case .comparison(let first, let chain):
            var left = try await evaluate(first, scope)
            for (op, expression) in chain {
                let right = try await evaluate(expression, scope)
                guard try Arithmetic.compare(op, left, right) else { return .bool(false) }
                left = right
            }
            return .bool(true)
        case .and(let left, let right):
            let value = try await evaluate(left, scope)
            return value.isTrue ? try await evaluate(right, scope) : value
        case .or(let left, let right):
            let value = try await evaluate(left, scope)
            return value.isTrue ? value : try await evaluate(right, scope)
        case .ternary(let condition, let then, let otherwise):
            return try await evaluate(try await evaluate(condition, scope).isTrue ? then : otherwise, scope)
        case .attribute(let value, let name):
            return try attribute(name, of: try await evaluate(value, scope))
        case .index(let container, let index):
            let value = try await evaluate(container, scope)
            let position = try await evaluate(index, scope)
            if case .range(let range) = value {
                return .int(range.value(at: try Self.position(position, count: range.count)))
            }
            let items = try Self.items(of: value)
            return items[try Self.position(position, count: items.count)]
        case .slice(let container, let from, let to):
            let value = try await evaluate(container, scope)
            let items = try Self.items(of: value)
            let start = try await bound(from, 0, items.count, scope)
            let end = try await bound(to, items.count, items.count, scope)
            let part = start < end ? Array(items[start..<end]) : []
            switch value {
            case .string: return .string(part.map(\.text).joined())
            case .tuple: return .tuple(try PySequence(part))
            default: return .list(try PySequence(part))
            }
        case .call(let function, let arguments, let named):
            let callee = try await evaluate(function, scope)
            let values = try await evaluate(arguments, scope)
            var names: [(name: String, value: PyValue)] = []
            for argument in named { names.append((argument.name, try await evaluate(argument.value, scope))) }
            return try await call(callee, values, names)
        }
    }

    private func evaluate(_ expressions: [Expression], _ scope: Scope) async throws -> [PyValue] {
        var values: [PyValue] = []
        for expression in expressions { values.append(try await evaluate(expression, scope)) }
        return values
    }

    private func bound(_ expression: Expression?, _ defaultValue: Int, _ count: Int, _ scope: Scope) async throws -> Int {
        guard let expression else { return defaultValue }
        guard let value = try await evaluate(expression, scope).integer else {
            throw PythonError(tr("le numéro de case doit être un nombre entier.", "the position must be a whole number."))
        }
        return value < 0 ? max(0, count + max(value, -count)) : min(value, count)
    }

    private func attribute(_ name: String, of value: PyValue) throws -> PyValue {
        let known: [String]
        switch value {
        case .robot:
            guard PythonLibrary.command(name) != nil else {
                throw PythonError(tr("« \(name) » n'existe pas pour \(value.typeName).", "“\(name)” does not exist for \(value.typeName).")
                                  + PythonLibrary.commandHint(for: name))
            }
            return .method(value, name)
        case .list: known = PythonLibrary.listMethods
        case .string: known = PythonLibrary.textMethods
        default: known = []
        }
        guard known.contains(name) else {
            throw PythonError(tr("« \(name) » n'existe pas pour \(value.typeName).", "“\(name)” does not exist for \(value.typeName).") + Suggestion.hint(for: name, among: known))
        }
        return .method(value, name)
    }

    // MARK: - Appels

    private func call(_ callee: PyValue, _ arguments: [PyValue], _ named: [(name: String, value: PyValue)]) async throws -> PyValue {
        switch callee {
        case .function(let definition):
            return try await call(definition, arguments, named)
        case .method(.robot, let name):
            let command = PythonLibrary.command(name) ?? name
            let parameters = (PythonLibrary.robotMethods[command] ?? []).map(PythonLibrary.shownParameter)
            let known = named.map { (name: PythonLibrary.shownParameter(PythonLibrary.frenchParameter($0.name)), value: $0.value) }
            let bound = try Self.bind(name, parameters, arguments, known)
            let values = Dictionary(uniqueKeysWithValues: bound.map { (PythonLibrary.frenchParameter($0.key), $0.value) })
            onWait()
            let result = try await robot.call(command, writtenAs: name, values)
            sliceStart = ProcessInfo.processInfo.systemUptime
            return result
        case .method(let value, let name):
            guard named.isEmpty else { throw PythonError(tr("« \(name) » n'accepte pas de valeur avec un nom.", "“\(name)” does not accept a value with a name.")) }
            return try Methods.call(name, on: value, arguments)
        case .builtin(let name):
            guard named.isEmpty else { throw PythonError(tr("« \(name) » n'accepte pas de valeur avec un nom.", "“\(name)” does not accept a value with a name.")) }
            return try await builtin(name, arguments)
        default:
            throw PythonError(tr("\(callee.typeName) n'est pas une fonction : enlève les parenthèses.", "\(callee.typeName) is not a function: remove the brackets."))
        }
    }

    /// Associe les valeurs données aux paramètres.
    private static func bind(_ function: String, _ parameters: [String], _ arguments: [PyValue],
                             _ named: [(name: String, value: PyValue)]) throws -> [String: PyValue] {
        guard arguments.count <= parameters.count else {
            let limit = parameters.isEmpty ? tr("aucune valeur", "no value") : tr("au plus \(plural(parameters.count, "valeur"))", "at most \(plural(parameters.count, "value"))")
            throw PythonError(tr("« \(function) » accepte \(limit), et tu en donnes \(arguments.count).", "“\(function)” accepts \(limit), and you give \(arguments.count)."))
        }
        var values = Dictionary(uniqueKeysWithValues: zip(parameters, arguments))
        for (name, value) in named {
            guard parameters.contains(name) else {
                throw PythonError(tr("« \(function) » n'a pas de valeur « \(name) ».", "“\(function)” has no value called “\(name)”.") + Suggestion.hint(for: name, among: parameters))
            }
            guard values[name] == nil else { throw PythonError(tr("« \(name) » est donné deux fois.", "“\(name)” is given twice.")) }
            values[name] = value
        }
        return values
    }

    private func call(_ definition: FunctionDefinition, _ arguments: [PyValue],
                      _ named: [(name: String, value: PyValue)]) async throws -> PyValue {
        let callLine = line
        guard calls < Self.maximumCalls else {
            throw PythonError(tr("la fonction « \(definition.name) » s'appelle elle-même sans fin.", "the function “\(definition.name)” calls itself forever."))
        }
        calls += 1
        defer { calls -= 1 }
        let scope = Scope(definition)
        scope.values = try Self.bind(definition.name, definition.parameters.map(\.name), arguments, named)
        for parameter in definition.parameters where scope.values[parameter.name] == nil {
            guard let defaultValue = parameter.defaultValue else {
                throw PythonError(tr("il manque la valeur « \(parameter.name) » pour « \(definition.name) ».", "the value “\(parameter.name)” is missing for “\(definition.name)”."))
            }
            scope.values[parameter.name] = try await evaluate(defaultValue, globals)
        }
        let flow = try await execute(definition.body, scope)
        line = callLine
        if case .returned(let value) = flow { return value }
        return .none
    }

    private func builtin(_ name: String, _ arguments: [PyValue]) async throws -> PyValue {
        switch name {
        case "print":
            onPrint(String(arguments.map(\.text).joined(separator: " ").prefix(2000)))
            return .none
        case "attendre", "wait":
            guard arguments.count == 1, let seconds = arguments[0].double else {
                throw PythonError(tr("donne la durée en secondes. Exemple : attendre(1)", "give the duration in seconds. Example: wait(1)"))
            }
            guard seconds >= 0 else { throw PythonError(tr("la durée ne peut pas être négative.", "the duration can't be negative.")) }
            onWait()
            try await Task.sleep(nanoseconds: UInt64(min(seconds, 86_400) * 1_000_000_000))
            sliceStart = ProcessInfo.processInfo.systemUptime
            return .none
        default:
            return try Builtins.call(name, arguments, items: Self.items)
        }
    }
}
