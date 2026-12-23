package fr.blockwork.hub

import fr.blockwork.i18n.tr

/** Message montant (hub → app) décodé. */
sealed interface Message {
    /** Hub Properties (doc §3.5). */
    data class Property(val property: Int, val operation: Int, val payload: List<Int>) : Message {
        val batteryPercent get() = if (property == HubProperty.BATTERY) payload.firstOrNull() else null
        val buttonPressed get() = if (property == HubProperty.BUTTON) payload.firstOrNull()?.let { it != 0 } else null
    }
    data class Action(val action: Int) : Message
    data class Alert(val type: Int, val payload: Int?) : Message
    /** Hub Attached I/O (doc §3.8). */
    data class Detached(val port: Int) : Message
    data class Attached(val port: Int, val ioType: Int) : Message
    data class AttachedVirtual(val port: Int, val ioType: Int, val portA: Int, val portB: Int) : Message
    data class HubErrorMessage(val commandType: Int, val code: Int) : Message
    /** Port Information, type « Mode Info » (doc §3.19) ; `modeCount` est nul pour les autres types. */
    data class PortInformation(val port: Int, val type: Int, val modeCount: Int) : Message
    /** Port Mode Information (doc §3.20) ; `name` est nul pour les autres informations que le nom. */
    data class ModeInformation(val port: Int, val mode: Int, val name: String?) : Message
    data class PortValue(val port: Int, val payload: List<Int>) : Message
    data class InputFormat(val port: Int, val mode: Int, val delta: Int, val notify: Boolean) : Message
    /** Couples port / état (doc §3.32). */
    data class OutputFeedback(val ports: List<Pair<Int, Int>>) : Message
    data class Unknown(val type: Int, val payload: List<Int>) : Message
}

class DecodingException(message: String) : Exception(message)

/** Décodage des messages montants. */
object Decoder {
    /** Décode une notification complète de la caractéristique 1624. */
    fun decode(data: ByteArray): Message {
        val all = data.unsigned()
        if (all.size < 3) throw DecodingException(tr("trop court", "too short"))
        // Longueur sur 1 octet, ou 2 si le bit 7 du premier est levé (doc §3.2).
        val isLong = all[0] and 0x80 != 0
        val declared = if (isLong) (all[0] and 0x7F) or (all[1] shl 7) else all[0]
        val header = if (isLong) 4 else 3
        if (declared < header || declared > all.size) throw DecodingException(tr("longueur $declared au lieu de ${all.size}", "length $declared instead of ${all.size}"))
        val type = all[header - 1]
        val body = all.subList(header, declared)

        fun need(count: Int) {
            if (body.size < count) throw DecodingException(tr("message 0x%02X incomplet", "incomplete message 0x%02X").format(type))
        }
        return when (type) {
            MessageType.HUB_PROPERTIES -> { need(2); Message.Property(body[0], body[1], body.drop(2)) }
            MessageType.HUB_ACTIONS -> { need(1); Message.Action(body[0]) }
            MessageType.HUB_ALERTS -> { need(2); Message.Alert(body[0], body.getOrNull(2)) }
            MessageType.HUB_ATTACHED_IO -> {
                need(2)
                when (body[1]) {
                    0 -> Message.Detached(body[0])
                    1 -> { need(4); Message.Attached(body[0], body.u16(2)) }
                    2 -> { need(6); Message.AttachedVirtual(body[0], body.u16(2), body[4], body[5]) }
                    else -> throw DecodingException(tr("événement de port inconnu", "unknown port event"))
                }
            }
            MessageType.GENERIC_ERROR -> { need(2); Message.HubErrorMessage(body[0], body[1]) }
            MessageType.PORT_INFORMATION -> {
                need(2)
                val isModeInfo = body[1] == PortInformationType.MODE_INFO
                if (isModeInfo) need(8)
                Message.PortInformation(body[0], body[1], if (isModeInfo) body[3] else 0)
            }
            MessageType.PORT_MODE_INFORMATION -> {
                need(3)
                val name = body.drop(3).takeWhile { it != 0 }
                Message.ModeInformation(body[0], body[1],
                    if (body[2] == MODE_NAME) bytes(*name.toIntArray()).toString(Charsets.UTF_8) else null)
            }
            // La doc autorise plusieurs ports par message, mais la taille de chaque valeur dépend
            // du format du port : on traite le cas courant, un seul port.
            MessageType.PORT_VALUE_SINGLE -> { need(1); Message.PortValue(body[0], body.drop(1)) }
            MessageType.PORT_INPUT_FORMAT_SINGLE -> { need(7); Message.InputFormat(body[0], body[1], body.i32(2), body[6] != 0) }
            MessageType.PORT_OUTPUT_COMMAND_FEEDBACK -> {
                need(2)
                if (body.size % 2 != 0) throw DecodingException(tr("retour de commande incomplet", "incomplete command feedback"))
                Message.OutputFeedback(body.chunked(2).map { it[0] to it[1] })
            }
            else -> Message.Unknown(type, body.toList())
        }
    }
}
