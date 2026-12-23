package nl.streamcore.mesh

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import java.io.Closeable
import java.net.InetAddress
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** Unauthenticated local endpoint hint only. No peer ID, device name, MAC or catalog data. */
internal object BleEndpoint {
    val SERVICE: ParcelUuid get() = ParcelUuid(UUID.fromString("7955f7c2-2833-4ee7-81e2-90fb44c15d31"))
    const val SIZE = 6
    fun encode(address: InetAddress, port: Int): ByteArray {
        require(LanAddresses.privateAddress(address) && port in 1..65535)
        return address.address + byteArrayOf((port ushr 8).toByte(), port.toByte())
    }
    fun decode(data: ByteArray?, allowed: (InetAddress) -> Boolean): DiscoveryHint? {
        if (data == null || data.size != SIZE) return null
        val address = InetAddress.getByAddress(data.copyOfRange(0, 4))
        val port = ((data[4].toInt() and 255) shl 8) or (data[5].toInt() and 255)
        if (!LanAddresses.privateAddress(address) || !allowed(address) || port == 0) return null
        return DiscoveryHint("BLE", checkNotNull(address.hostAddress), port)
    }
}
internal object BlePermissions {
    fun required(advertise: Boolean): Array<String> = if (Build.VERSION.SDK_INT >= 31) {
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT,
            if (advertise) Manifest.permission.BLUETOOTH_ADVERTISE else Manifest.permission.BLUETOOTH_SCAN)
    } else if (advertise) emptyArray() else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    fun granted(context: Context, advertise: Boolean) = required(advertise).all {
        context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }
}

/** Advertising only while the user-started, pinned LAN listener exists. */
@SuppressLint("MissingPermission")
internal class BleAdvertisement(context: Context, address: InetAddress, port: Int,
    private val status: (Boolean) -> Unit) : Closeable {
    private val closed = AtomicBoolean(false)
    private val advertiser = run {
        require(BlePermissions.granted(context, true))
        checkNotNull(context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeAdvertiser)
    }
    private val callback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            if (closed.get()) runCatching { advertiser.stopAdvertising(this) } else status(true)
        }
        override fun onStartFailure(errorCode: Int) { if (!closed.get()) status(false) }
    }
    init {
        val settings = AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
            .setConnectable(false).setTimeout(45_000).build()
        val data = AdvertiseData.Builder().setIncludeDeviceName(false).setIncludeTxPowerLevel(false)
            .addServiceData(BleEndpoint.SERVICE, BleEndpoint.encode(address, port)).build()
        advertiser.startAdvertising(settings, data, callback)
    }
    override fun close() {
        if (closed.compareAndSet(false, true)) runCatching { advertiser.stopAdvertising(callback) }
    }
}

/** Explicit 20-second BLE scan; bounded results, no GATT, no automatic connection. */
@SuppressLint("MissingPermission")
internal class BleDiscovery(context: Context, private val allowed: (InetAddress) -> Boolean,
    private val onHints: (List<DiscoveryHint>) -> Unit, private val onFinished: (String) -> Unit) : Closeable {
    private val scanner = run {
        require(BlePermissions.granted(context, false))
        checkNotNull(context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner)
    }
    private val main = Handler(Looper.getMainLooper())
    private var closed = false
    private var started = false
    private val hints = linkedMapOf<Pair<String, Int>, DiscoveryHint>()
    private val timeout = Runnable { finish("BLE discovery finished. Select an endpoint or enter it manually.") }
    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (closed) return
            val hint = BleEndpoint.decode(result.scanRecord?.getServiceData(BleEndpoint.SERVICE), allowed) ?: return
            val key = hint.address to hint.port
            if (hints.size < DiscoveryPolicy.MAX_HINTS && key !in hints) {
                hints[key] = hint
                onHints(hints.values.toList())
            }
        }
        override fun onScanFailed(errorCode: Int) { finish("BLE discovery unavailable. Use mDNS or manual entry.") }
    }
    fun start() {
        check(!closed && !started)
        main.postDelayed(timeout, 20_000)
        try {
            val filter = ScanFilter.Builder().setServiceData(BleEndpoint.SERVICE,
                ByteArray(BleEndpoint.SIZE), ByteArray(BleEndpoint.SIZE)).build()
            started = true
            scanner.startScan(listOf(filter), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
        } catch (_: Exception) { finish("BLE discovery unavailable. Use mDNS or manual entry.") }
    }
    private fun finish(message: String) {
        if (closed) return
        close()
        onFinished(message)
    }
    override fun close() {
        if (closed) return
        closed = true
        main.removeCallbacks(timeout)
        if (started) runCatching { scanner.stopScan(callback) }
        hints.clear()
    }
}
