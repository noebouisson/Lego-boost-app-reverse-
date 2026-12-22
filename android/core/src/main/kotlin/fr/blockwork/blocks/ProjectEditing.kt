package fr.blockwork.blocks

/** Séquence de blocs : un script du canvas ou une branche d'un conteneur. */
sealed interface SequenceRef {
    data class OfScript(val id: String) : SequenceRef
    data class OfBranch(val parent: String, val index: Int) : SequenceRef
}

/** Emplacement de paramètre d'un bloc. */
data class SlotRef(val parent: String, val key: String)

/** Endroit où déposer des blocs. */
sealed interface BlockLocation {
    data class InSequence(val ref: SequenceRef, val index: Int) : BlockLocation
    data class InSlot(val slot: SlotRef) : BlockLocation
}

// MARK: Lecture

/** Blocs directement contenus dans celui-ci : paramètres et sous-séquences. */
private val Block.children: List<Block>
    get() = inputs.values.mapNotNull { (it as? Value.Reporter)?.block } + branches.flatten()

private fun List<Block>.find(id: String): Block? {
    for (block in this) {
        if (block.id == id) return block
        block.children.find(id)?.let { return it }
    }
    return null
}

fun Project.findBlock(id: String): Block? = scripts.firstNotNullOfOrNull { it.blocks.find(id) }

fun Project.blocksIn(ref: SequenceRef): List<Block>? = when (ref) {
    is SequenceRef.OfScript -> scripts.firstOrNull { it.id == ref.id }?.blocks
    is SequenceRef.OfBranch -> findBlock(ref.parent)?.branches?.getOrNull(ref.index)
}

/** Identifiants de tous les blocs, descendants compris. */
fun List<Block>.allIds(): Set<String> = flatMap { listOf(it.id) + it.children.allIds() }.toSet()

// MARK: Modification

/** Remplace un bloc. Rend la même liste si le bloc n'y est pas. */
private fun List<Block>.update(id: String, transform: (Block) -> Block): List<Block> =
    if (find(id) == null) this else map { block ->
        if (block.id == id) transform(block) else block.copy(
            inputs = block.inputs.mapValues { (_, value) ->
                if (value is Value.Reporter) Value.Reporter(listOf(value.block).update(id, transform)[0]) else value
            },
            branches = block.branches.map { it.update(id, transform) })
    }

fun Project.updateBlock(id: String, transform: (Block) -> Block): Project =
    copy(scripts = scripts.map { it.copy(blocks = it.blocks.update(id, transform)) })

/** Blocs saisis, et ce qui reste. */
data class Detached<T>(val removed: List<Block>, val rest: T)

private fun List<Block>.detach(id: String): Detached<List<Block>>? {
    val index = indexOfFirst { it.id == id }
    if (index >= 0) return Detached(drop(index), take(index))
    forEachIndexed { position, block ->
        block.detachInside(id)?.let { (removed, rest) ->
            return Detached(removed, toMutableList().also { it[position] = rest })
        }
    }
    return null
}

private fun Block.detachInside(id: String): Detached<Block>? {
    for ((key, value) in inputs) {
        val child = (value as? Value.Reporter)?.block ?: continue
        if (child.id == id) {
            val kind = BlockCatalog.spec(opcode).input(key)?.kind
            return Detached(listOf(child), copy(inputs = inputs + (key to (kind?.let { BlockCatalog.defaultValue(it) } ?: Value.Num(0.0)))))
        }
        child.detachInside(id)?.let { (removed, rest) ->
            return Detached(removed, copy(inputs = inputs + (key to Value.Reporter(rest))))
        }
    }
    branches.forEachIndexed { index, branch ->
        branch.detach(id)?.let { (removed, rest) ->
            return Detached(removed, copy(branches = branches.toMutableList().also { it[index] = rest }))
        }
    }
    return null
}

/**
 * Retire le bloc et ceux qui le suivent dans sa séquence, ou le bloc seul s'il est dans un paramètre.
 * Les scripts vidés sont supprimés ; un paramètre libéré reprend sa valeur par défaut.
 */
fun Project.detach(id: String): Detached<Project> {
    scripts.forEachIndexed { index, script ->
        script.blocks.detach(id)?.let { (removed, rest) ->
            val updated = scripts.toMutableList().also { it[index] = script.copy(blocks = rest) }
            return Detached(removed, copy(scripts = updated.filter { it.blocks.isNotEmpty() }))
        }
    }
    return Detached(emptyList(), this)
}

/** Vrai si ces blocs peuvent être déposés à cet endroit. */
fun Project.canInsert(blocks: List<Block>, location: BlockLocation): Boolean {
    if (blocks.isEmpty()) return false
    val shapes = blocks.map { it.shape }
    return when (location) {
        is BlockLocation.InSlot -> {
            val input = findBlock(location.slot.parent)?.let { BlockCatalog.spec(it.opcode).input(location.slot.key) }
            blocks.size == 1 && input != null && BlockCatalog.accepts(input.kind, shapes[0])
        }
        is BlockLocation.InSequence -> {
            val existing = blocksIn(location.ref) ?: return false
            if (!shapes.all { it.isSequenceBlock } || location.index !in 0..existing.size) return false
            // Un déclencheur ne peut être qu'en tête du groupe…
            if (BlockShape.TRIGGER in shapes.drop(1)) return false
            val hasTrigger = existing.firstOrNull()?.shape == BlockShape.TRIGGER
            // … et en tête d'un script qui n'en a pas déjà.
            if (shapes[0] == BlockShape.TRIGGER) location.ref is SequenceRef.OfScript && location.index == 0 && !hasTrigger
            else !(hasTrigger && location.index == 0)
        }
    }
}

/** Résultat d'un dépôt. `displaced` est le bloc qui occupait le paramètre visé. */
data class Insertion(val project: Project, val displaced: Block?)

/** Dépose des blocs, ou rend null si l'endroit ne convient pas. */
fun Project.insert(blocks: List<Block>, location: BlockLocation): Insertion? {
    if (!canInsert(blocks, location)) return null
    fun List<Block>.with(index: Int) = take(index) + blocks + drop(index)
    return when (location) {
        is BlockLocation.InSlot -> {
            val (parent, key) = location.slot
            val old = (findBlock(parent)?.inputs?.get(key) as? Value.Reporter)?.block
            Insertion(updateBlock(parent) { it.copy(inputs = it.inputs + (key to Value.Reporter(blocks[0]))) }, old)
        }
        is BlockLocation.InSequence -> when (val ref = location.ref) {
            is SequenceRef.OfScript -> Insertion(copy(scripts = scripts.map {
                if (it.id == ref.id) it.copy(blocks = it.blocks.with(location.index)) else it
            }), null)
            is SequenceRef.OfBranch -> Insertion(updateBlock(ref.parent) { block ->
                block.copy(branches = block.branches.mapIndexed { i, branch -> if (i == ref.index) branch.with(location.index) else branch })
            }, null)
        }
    }
}

/** Ajoute une variable si elle n'existe pas. */
fun Project.addVariable(rawName: String): Project {
    val name = rawName.trim()
    return if (name.isEmpty() || name in variables) this else copy(variables = variables + name)
}

/** Déclare dans le projet les variables citées par des blocs. */
fun Project.registerVariables(blocks: List<Block>): Project = blocks.fold(this) { project, block ->
    val named = block.inputs.values.filterIsInstance<Value.Variable>().fold(project) { p, v -> p.addVariable(v.name) }
    named.registerVariables(block.children)
}
