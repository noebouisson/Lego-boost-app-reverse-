import Foundation

indirect enum Expression {
    enum FormatPart {
        case text(String)
        /// Valeur, et nombre de décimales pour « :.2f ».
        case value(Expression, decimals: Int?)
    }

    case constant(PyValue)
    case name(String)
    case formatted([FormatPart])
    case list([Expression])
    case tuple([Expression])
    case negate(Expression)
    case not(Expression)
    case binary(String, Expression, Expression)
    case comparison(Expression, [(op: String, right: Expression)])
    case and(Expression, Expression)
    case or(Expression, Expression)
    case ternary(condition: Expression, then: Expression, otherwise: Expression)
    case call(Expression, [Expression], [(name: String, value: Expression)])
    case attribute(Expression, String)
    case index(Expression, Expression)
    case slice(Expression, from: Expression?, to: Expression?)
}

struct Statement {
    indirect enum Kind {
        case expression(Expression)
        case assign(target: Expression, value: Expression)
        case augmented(target: Expression, op: String, value: Expression)
        /// Branches « si / sinon si », puis « sinon ».
        case conditional([(condition: Expression, line: Int, body: [Statement])], otherwise: [Statement])
        case whileLoop(Expression, [Statement])
        case forLoop(target: Expression, Expression, [Statement])
        case function(FunctionDefinition)
        case returnValue(Expression?)
        case global([String])
        case breakLoop, continueLoop, pass
    }

    var line: Int
    var kind: Kind
}

final class FunctionDefinition {
    let name: String
    let parameters: [(name: String, defaultValue: Expression?)]
    let body: [Statement]
    /// Noms créés dans la fonction, donc invisibles du reste du programme.
    let locals: Set<String>

    init(name: String, parameters: [(name: String, defaultValue: Expression?)], body: [Statement]) {
        self.name = name
        self.parameters = parameters
        self.body = body
        var assigned = Set(parameters.map(\.name))
        var globals: Set<String> = []
        Self.collect(body, &assigned, &globals)
        locals = assigned.subtracting(globals)
    }

    private static func collect(_ body: [Statement], _ assigned: inout Set<String>, _ globals: inout Set<String>) {
        for statement in body {
            switch statement.kind {
            case .assign(let target, _), .augmented(let target, _, _):
                names(target, &assigned)
            case .conditional(let branches, let otherwise):
                for branch in branches { collect(branch.body, &assigned, &globals) }
                collect(otherwise, &assigned, &globals)
            case .whileLoop(_, let body):
                collect(body, &assigned, &globals)
            case .forLoop(let target, _, let body):
                names(target, &assigned)
                collect(body, &assigned, &globals)
            case .function(let definition):
                assigned.insert(definition.name)
            case .global(let names):
                globals.formUnion(names)
            case .expression, .returnValue, .breakLoop, .continueLoop, .pass:
                break
            }
        }
    }

    private static func names(_ target: Expression, _ result: inout Set<String>) {
        switch target {
        case .name(let name): result.insert(name)
        case .tuple(let items): items.forEach { names($0, &result) }
        default: break
        }
    }
}
