package fr.blockwork.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelUuid
import androidx.core.location.LocationManagerCompat
import fr.blockwork.hub.HubTransport
import fr.blockwork.hub.Lwp
import fr.blockwork.hub.TransportEvent
import fr.blockwork.hub.TransportState
import fr.blockwork.i18n.tr
import java.util.UUID
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Transport Bluetooth Low Energy : recherche, connexion, reconnexion automatique.
 * Tout l'état est manipulé sur `handler`.
 */
@SuppressLint("MissingPermission") // Vérifiée dans `proceed`, avant tout appel.
class BleTransport(private val context: Context) : HubTransport {
    private val channel = Channel<TransportEvent>(Channel.UNLIMITED)
    override val events = channel.receiveAsFlow()

    private val thread = HandlerThread("bluetooth").apply { start() }
    private val handler = Handler(thread.looper)
    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val service = UUID.fromString(Lwp.SERVICE_UUID)
    private val characteristicId = UUID.fromString(Lwp.CHARACTERISTIC_UUID)

    private var wantsConnection = false
    private var isScanning = false
    private var device: BluetoothDevice? = null
    private var gatt: BluetoothGatt? = null
    /** Non nul une fois les notifications actives : le hub est prêt. */
    private var characteristic: BluetoothGattCharacteristic? = null
    private val queue = ArrayDeque<ByteArray>()
    private var isWriting = false

    private val bluetoothSwitch = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                BluetoothAdapter.STATE_ON -> proceed()
                BluetoothAdapter.STATE_OFF -> {
                    isScanning = false
                    closeGatt()
                    proceed()
                }
            }
        }
    }

    init {
        context.registerReceiver(bluetoothSwitch, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), null, handler)
    }

    // MARK: HubTransport

    override fun start() = onHandler {
        wantsConnection = true
        proceed()
    }

    override fun stop() = onHandler {
        wantsConnection = false
        stopScan()
        closeGatt()
        device = null
        emit(TransportState.Idle)
    }

    override fun send(data: ByteArray) = onHandler {
        if (characteristic == null) return@onHandler
        queue += data
        writeNext()
    }

    override fun close() {
        stop()
        onHandler {
            context.unregisterReceiver(bluetoothSwitch)
            channel.close()
            thread.quitSafely()
        }
    }

    // MARK: Interne

    private fun onHandler(action: () -> Unit) { handler.post(action) }
    private fun emit(state: TransportState) { channel.trySend(TransportEvent.State(state)) }
    private fun unavailable(reason: String) = emit(TransportState.Unavailable(reason))

    /** Lance la recherche ou la reconnexion selon l'état du Bluetooth. */
    private fun proceed() {
        if (!wantsConnection) return
        val adapter = adapter
        when {
            adapter == null || !context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) ->
                unavailable(tr("Cet appareil ne prend pas en charge le Bluetooth Low Energy.", "This device does not support Bluetooth Low Energy."))
            permissions().any { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED } ->
                unavailable(tr("L'accès au Bluetooth n'est pas autorisé pour cette app.", "This app is not allowed to use Bluetooth."))
            !adapter.isEnabled -> unavailable(tr("Le Bluetooth est désactivé.", "Bluetooth is turned off."))
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
                !LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java)) ->
                unavailable(tr("Active la localisation : cet Android en a besoin pour chercher le hub.", "Turn on location: this version of Android needs it to look for the hub."))
            device != null -> {
                if (characteristic != null) return
                emit(TransportState.Reconnecting)
                connect(waits = true)
            }
            !isScanning -> {
                val scanner = adapter.bluetoothLeScanner ?: return unavailable(tr("Le Bluetooth est désactivé.", "Bluetooth is turned off."))
                emit(TransportState.Scanning)
                isScanning = true
                scanner.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(service)).build()),
                    ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCallback)
            }
        }
    }

    private fun stopScan() {
        if (!isScanning) return
        isScanning = false
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
    }

    /** `waits` : demande en attente sans expiration, qui aboutit dès que le hub est rallumé. */
    private fun connect(waits: Boolean) {
        closeGatt()
        gatt = device?.connectGatt(context, waits, gattCallback, BluetoothDevice.TRANSPORT_LE,
            BluetoothDevice.PHY_LE_1M_MASK, handler)
    }

    private fun closeGatt() {
        characteristic = null
        queue.clear()
        isWriting = false
        gatt?.run {
            runCatching { disconnect() }
            close()
        }
        gatt = null
    }

    /** Coupe et recommence : le hub ne répond pas comme prévu. */
    private fun restart() {
        closeGatt()
        device = null
        proceed()
    }

    /** Vrai si l'annonce vient du hub visé (doc §2 : octet « System Type »). */
    private fun isTargetHub(result: ScanResult): Boolean {
        val record = result.scanRecord ?: return true
        // Sans données fabricant, le filtre sur le service suffit.
        if ((record.manufacturerSpecificData?.size() ?: 0) == 0) return true
        // Android retire l'identifiant fabricant : restent l'état du bouton, puis le type de système.
        val data = record.getManufacturerSpecificData(Lwp.MANUFACTURER_ID) ?: return false
        return data.size < 2 || (data[1].toInt() and 0xFF) == Lwp.MOVE_HUB_SYSTEM_TYPE
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) = onHandler {
            if (!wantsConnection || !isScanning || device != null || !isTargetHub(result)) return@onHandler
            stopScan()
            device = result.device
            emit(TransportState.Connecting)
            connect(waits = false)
        }

        override fun onScanFailed(errorCode: Int) = onHandler {
            isScanning = false
            if (wantsConnection) unavailable(tr("La recherche Bluetooth a échoué (code $errorCode). Réessaie dans 30 secondes.", "The Bluetooth search failed (code $errorCode). Try again in 30 seconds."))
        }
    }

    // MARK: Envoi

    /** Android n'accepte qu'une écriture à la fois : les autres attendent leur tour. */
    private fun writeNext(attempt: Int = 0) {
        val target = characteristic ?: return
        val gatt = gatt ?: return
        if (isWriting) return
        val data = queue.firstOrNull() ?: return
        // La doc annonce « write without response » mais précise que l'écriture se fait
        // avec réponse tant que le contrôle de flux n'est pas implémenté.
        val type = if ((target.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        isWriting = true
        if (write(gatt, target, data, type)) {
            queue.removeFirst()
            return
        }
        // Pile Bluetooth occupée : nouvel essai un peu plus tard.
        handler.postDelayed({
            if (characteristic !== target) return@postDelayed
            isWriting = false
            if (attempt >= 20) queue.removeFirstOrNull()
            writeNext(if (attempt >= 20) 0 else attempt + 1)
        }, 15)
    }

    @Suppress("DEPRECATION")
    private fun write(gatt: BluetoothGatt, target: BluetoothGattCharacteristic, data: ByteArray, type: Int): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return gatt.writeCharacteristic(target, data, type) == BluetoothStatusCodes.SUCCESS
        }
        target.writeType = type
        target.value = data
        return gatt.writeCharacteristic(target)
    }

    @Suppress("DEPRECATION")
    private fun enableNotifications(gatt: BluetoothGatt, target: BluetoothGattCharacteristic): Boolean {
        if (!gatt.setCharacteristicNotification(target, true)) return false
        val descriptor = target.getDescriptor(NOTIFICATION_SETTING) ?: return false
        val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
        }
        descriptor.value = value
        return gatt.writeDescriptor(descriptor)
    }

    // MARK: Réponses du hub (reçues sur `handler`)

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(source: BluetoothGatt, status: Int, newState: Int) {
            if (source !== gatt) return
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                source.discoverServices()
                return
            }
            val wasReady = characteristic != null
            closeGatt()
            if (!wantsConnection) return
            // Jamais prêt : on repart d'une recherche, le hub a peut-être changé d'adresse.
            if (!wasReady) device = null
            proceed()
        }

        override fun onServicesDiscovered(source: BluetoothGatt, status: Int) {
            if (source !== gatt) return
            val found = source.getService(service)?.getCharacteristic(characteristicId)
            if (found == null || !enableNotifications(source, found)) restart()
        }

        override fun onDescriptorWrite(source: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (source !== gatt || descriptor.uuid != NOTIFICATION_SETTING) return
            if (status != BluetoothGatt.GATT_SUCCESS) return restart()
            characteristic = descriptor.characteristic
            emit(TransportState.Connected(source.device.name ?: "Hub"))
        }

        override fun onCharacteristicWrite(source: BluetoothGatt, written: BluetoothGattCharacteristic, status: Int) {
            if (source !== gatt) return
            isWriting = false
            writeNext()
        }

        override fun onCharacteristicChanged(source: BluetoothGatt, changed: BluetoothGattCharacteristic, value: ByteArray) {
            if (source === gatt) channel.trySend(TransportEvent.Data(value.copyOf()))
        }

        @Deprecated("Android 12 et moins")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(source: BluetoothGatt, changed: BluetoothGattCharacteristic) {
            if (source === gatt) changed.value?.let { channel.trySend(TransportEvent.Data(it.copyOf())) }
        }
    }

    companion object {
        /** Descripteur standard « Client Characteristic Configuration ». */
        private val NOTIFICATION_SETTING = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        /** Autorisations à demander avant de chercher un hub. */
        fun permissions(): List<String> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
}
