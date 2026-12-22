package fr.blockwork

import fr.blockwork.hub.*
import kotlin.math.abs
import kotlin.test.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay

class CodecTest {
    private fun assertBytes(actual: ByteArray, vararg expected: Int) = assertEquals(bytes(*expected).hex(), actual.hex())

    @Test fun encodesMessages() {
        assertBytes(Encoder.hubProperty(HubProperty.BATTERY, PropertyOperation.ENABLE_UPDATES), 0x05, 0, 0x01, 0x06, 0x02)
        assertBytes(Encoder.hubAction(HubAction.SWITCH_OFF), 0x04, 0, 0x02, 0x01)
        assertBytes(Encoder.portInputFormatSetup(2, 8, 1, true), 0x0A, 0, 0x41, 0x02, 0x08, 0x01, 0, 0, 0, 0x01)
        assertBytes(Encoder.portInformationRequest(1, PortInformationType.MODE_INFO), 0x05, 0, 0x21, 0x01, 0x01)
        assertBytes(Encoder.portModeNameRequest(1, 2), 0x06, 0, 0x22, 0x01, 0x02, 0)
        assertBytes(Encoder.startSpeedForDegrees(0, 360, 50),
            0x0E, 0, 0x81, 0, 0x11, 0x0B, 0x68, 0x01, 0, 0, 0x32, 0x64, 0x7F, 0)
        assertBytes(Encoder.startSpeedForTime(1, 1000, -100, MotorEndState.FLOAT),
            0x0C, 0, 0x81, 0x01, 0x11, 0x09, 0xE8, 0x03, 0x9C, 0x64, 0, 0)
    }

    @Test fun encodesDualAndDirectCommands() {
        assertBytes(Encoder.startSpeedDual(0x10, 30, -30), 0x0A, 0, 0x81, 0x10, 0x11, 0x08, 0x1E, 0xE2, 0x64, 0)
        assertBytes(Encoder.startSpeedForTimeDual(0x10, 500, 10, 20),
            0x0D, 0, 0x81, 0x10, 0x11, 0x0A, 0xF4, 0x01, 0x0A, 0x14, 0x64, 0x7F, 0)
        assertBytes(Encoder.startSpeedForDegreesDual(0x10, 90, 10, 20),
            0x0F, 0, 0x81, 0x10, 0x11, 0x0C, 0x5A, 0, 0, 0, 0x0A, 0x14, 0x64, 0x7F, 0)
        assertBytes(Encoder.startPower(0, MotorPower.BRAKE), 0x08, 0, 0x81, 0, 0x11, 0x51, 0, 0x7F)
        assertBytes(Encoder.setLedColor(0x32, LedColor.RED.code), 0x08, 0, 0x81, 0x32, 0x11, 0x51, 0, 0x09)
        assertBytes(Encoder.presetEncoder(0, -2), 0x0B, 0, 0x81, 0, 0x11, 0x51, 0x02, 0xFE, 0xFF, 0xFF, 0xFF)
    }

    @Test fun longMessagesUseTwoLengthBytes() {
        val data = Encoder.frame(MessageType.HUB_PROPERTIES, List(130) { 0xAA })
        assertEquals(134, data.size)
        assertEquals(listOf(0x86, 0x01), data.unsigned().take(2))
        assertEquals(128, (Decoder.decode(data) as Message.Property).payload.size)
    }

    @Test fun decodesMessages() {
        assertEquals(Message.Attached(2, IoType.VISION_SENSOR),
            Decoder.decode(bytes(0x0F, 0, 0x04, 0x02, 0x01, 0x25, 0, 0, 0, 0, 0x10, 0, 0, 0, 0x10)))
        assertEquals(Message.AttachedVirtual(0x10, IoType.INTERNAL_MOTOR, 0, 1),
            Decoder.decode(bytes(0x09, 0, 0x04, 0x10, 0x02, 0x27, 0, 0, 0x01)))
        assertEquals(Message.Detached(2), Decoder.decode(bytes(0x05, 0, 0x04, 0x02, 0)))
        assertEquals(Message.OutputFeedback(listOf(0 to 0x0A, 1 to 0x01)), Decoder.decode(bytes(0x07, 0, 0x82, 0, 0x0A, 0x01, 0x01)))
        val battery = Decoder.decode(bytes(0x06, 0, 0x01, 0x06, 0x06, 0x57)) as Message.Property
        assertEquals(87, battery.batteryPercent)
        assertNull(battery.buttonPressed)
        assertEquals(true, (Decoder.decode(bytes(0x06, 0, 0x01, 0x02, 0x06, 0x01)) as Message.Property).buttonPressed)
        val value = Decoder.decode(bytes(0x08, 0, 0x45, 0, 0x98, 0xFF, 0xFF, 0xFF)) as Message.PortValue
        assertEquals(-104, value.payload.i32(0))
        assertEquals(Message.InputFormat(2, 8, 1, true), Decoder.decode(bytes(0x0A, 0, 0x47, 0x02, 0x08, 0x01, 0, 0, 0, 0x01)))
        assertEquals(Message.ModeInformation(0, 2, "POS"), Decoder.decode(bytes(0x09, 0, 0x44, 0, 0x02, 0, 'P'.code, 'O'.code, 'S'.code)))
        assertEquals(Message.HubErrorMessage(0x81, 0x06), Decoder.decode(bytes(0x05, 0, 0x05, 0x81, 0x06)))
        assertEquals(Message.Unknown(0x7E, listOf(1)), Decoder.decode(bytes(0x04, 0, 0x7E, 0x01)))
    }

    @Test fun rejectsBrokenMessages() {
        for (data in listOf(bytes(0x05, 0), bytes(0x09, 0, 0x04, 0x10), bytes(0x04, 0, 0x82, 0), bytes(0x02, 0, 0x04), byteArrayOf())) {
            assertFailsWith<DecodingException> { Decoder.decode(data) }
        }
    }
}

class HubSessionTest {
    /** Faux hub accéléré : 1 s simulée = 20 ms réelles. */
    private class Rig(vision: Boolean = true, motor: Boolean = true) {
        val transport = SimulatedTransport(0.02, vision, motor)
        val log = Collector(transport.commandLog)
        val session = HubSession(transport)
        val state get() = session.state.value
    }

    private suspend fun rig(vision: Boolean = true, motor: Boolean = true) = Rig(vision, motor).also { rig ->
        rig.session.connect()
        rig.session.waitFor {
            it.isConnected && it.batteryPercent != null && it.portId(LogicalPort.MOTOR_AB) != null &&
                it.portId(LogicalPort.TILT) != null && it.motorPosition(LogicalPort.MOTOR_B) != null &&
                (!vision || it.portId(LogicalPort.VISION) != null) && (!motor || it.portId(LogicalPort.MOTOR_EXTERNAL) != null)
        }
    }

    @Test fun discoversPorts() = test {
        val state = rig().state
        assertEquals(listOf(0x00, 0x01, 0x10, 0x03, 0x32), listOf(LogicalPort.MOTOR_A, LogicalPort.MOTOR_B, LogicalPort.MOTOR_AB,
            LogicalPort.MOTOR_EXTERNAL, LogicalPort.LED).map { state.portId(it) })
        assertEquals(100, state.batteryPercent)
    }

    @Test fun timedRunWaitsForCompletion() = test {
        val rig = rig()
        val start = System.nanoTime()
        assertEquals(CommandOutcome.COMPLETED, rig.session.runForTime(LogicalPort.MOTOR_A, 50, 2000))
        val elapsed = (System.nanoTime() - start) / 1e9
        assertTrue(elapsed in 0.035..2.0, "$elapsed")
        rig.log.expect("Moteur A : vitesse 50 % pendant 2000 ms")
        // 2 s à 50 % de 900°/s = 900°.
        rig.session.waitFor { abs((it.motorPosition(LogicalPort.MOTOR_A) ?: 0) - 900) <= 2 }
    }

    @Test fun negativeAngleReversesDirection() = test {
        val rig = rig()
        assertEquals(CommandOutcome.COMPLETED, rig.session.runForDegrees(LogicalPort.MOTOR_EXTERNAL, 100, 360))
        rig.session.waitFor { abs((it.motorPosition(LogicalPort.MOTOR_EXTERNAL) ?: 0) - 360) <= 2 }
        assertEquals(CommandOutcome.COMPLETED, rig.session.runForDegrees(LogicalPort.MOTOR_EXTERNAL, 100, -360))
        rig.session.waitFor { abs(it.motorPosition(LogicalPort.MOTOR_EXTERNAL) ?: 99) <= 2 }
        rig.log.expect("Moteur externe : vitesse -100 % sur 360°")
    }

    @Test fun tankUsesVirtualPort() = test {
        val rig = rig()
        assertEquals(CommandOutcome.COMPLETED, rig.session.tankForTime(50, -50, 1000))
        rig.log.expect("Moteurs A+B : vitesses 50 % et -50 % pendant 1000 ms")
        rig.session.waitFor {
            abs((it.motorPosition(LogicalPort.MOTOR_A) ?: 0) - 450) <= 2 && abs((it.motorPosition(LogicalPort.MOTOR_B) ?: 0) + 450) <= 2
        }
    }

    @Test fun newCommandDiscardsPrevious() = test {
        val rig = rig()
        val first = async { rig.session.runForTime(LogicalPort.MOTOR_A, 20, 20_000) }
        delay(50)
        assertEquals(CommandOutcome.COMPLETED, rig.session.runForTime(LogicalPort.MOTOR_A, 80, 500))
        assertEquals(CommandOutcome.DISCARDED, first.await())
    }

    @Test fun stoppingMembersInterruptsVirtualPort() = test {
        val rig = rig()
        val tank = async { rig.session.tankForTime(30, 30, 20_000) }
        delay(50)
        rig.session.stop(LogicalPort.MOTOR_AB)
        assertEquals(CommandOutcome.DISCARDED, tank.await())
    }

    @Test fun cancellationThenStopAll() = test {
        val rig = rig()
        val run = async { rig.session.runForTime(LogicalPort.MOTOR_B, 40, 25_000) }
        delay(50)
        run.cancel()
        assertFailsWith<CancellationException> { run.await() }
        rig.session.stopAllMotors()
        rig.log.expect("Moteur B : arrêt (frein)")
    }

    @Test fun longRunFallsBackToStartThenStop() = test {
        // 40 s dépasse la limite Int16 du protocole : on vérifie l'annulation et l'arrêt qui suit.
        val rig = rig()
        val run = async { rig.session.runForTime(LogicalPort.MOTOR_A, 60, 40_000) }
        rig.log.expect("Moteur A : vitesse 60 %")
        run.cancel()
        rig.log.expect("Moteur A : arrêt (frein)")
    }

    @Test fun sensorsLedAndButton() = test {
        val rig = rig()
        rig.transport.inject(Injection.Color(SensorColor.RED))
        rig.transport.inject(Injection.Distance(4))
        rig.session.waitFor { it.color == SensorColor.RED && it.distance == 4 }
        rig.transport.inject(Injection.Color(null))
        rig.transport.inject(Injection.Distance(null))
        rig.session.waitFor { it.color == null && it.distance == null }
        rig.transport.inject(Injection.Button(true))
        rig.transport.inject(Injection.Battery(42))
        rig.session.waitFor { it.buttonPressed && it.batteryPercent == 42 }
        rig.session.setLed(LedColor.GREEN)
        rig.log.expect("LED : couleur n° 6")
    }

    @Test fun tiltAndShake() = test {
        val rig = rig()
        rig.transport.inject(Injection.Tilt(10, -5))
        rig.session.waitFor { it.tiltX == 10 && it.tiltY == -5 }
        val before = rig.state.shakeCount
        rig.transport.inject(Injection.Tilt(-30, 20))
        rig.session.waitFor { it.shakeCount == before + 1 }
    }

    @Test fun resetsRotation() = test {
        val rig = rig()
        rig.session.runForDegrees(LogicalPort.MOTOR_A, 100, 180)
        rig.session.resetRotation(LogicalPort.MOTOR_A)
        delay(50)
        assertEquals(0, rig.state.motorPosition(LogicalPort.MOTOR_A))
    }

    @Test fun missingDeviceAndDisconnection() = test {
        val rig = rig(vision = false, motor = false)
        assertFailsWith<HubException.DeviceMissing> { rig.session.runForTime(LogicalPort.MOTOR_EXTERNAL, 50, 100) }
        val pending = async { runCatching { rig.session.runForTime(LogicalPort.MOTOR_A, 50, 20_000) } }
        delay(50)
        rig.session.disconnect()
        assertIs<HubException.NotConnected>(pending.await().exceptionOrNull())
        assertFalse(rig.state.isConnected)
        assertTrue(rig.state.devices.isEmpty())
    }

    @Test fun reconnectsAfterDisconnection() = test {
        val rig = rig()
        rig.session.disconnect()
        rig.session.waitFor { !it.isConnected }
        rig.session.connect()
        rig.session.waitFor { it.portId(LogicalPort.MOTOR_AB) != null }
        assertEquals(CommandOutcome.COMPLETED, rig.session.runForTime(LogicalPort.MOTOR_A, 50, 100))
    }

    @Test fun modeNamesAreChecked() = test {
        val rig = Rig()
        val entries = Collector(rig.session.log)
        rig.session.connect()
        eventually { synchronized(entries.lines) { entries.lines.any { it.kind == HubLogEntry.Kind.INFO && "« SPEC 1 »" in it.text } } }
        assertFalse(synchronized(entries.lines) { entries.lines.any { it.kind == HubLogEntry.Kind.WARNING } })
    }
}
