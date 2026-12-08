package qurbpay.app.simulation

import android.Manifest
import android.annotation.SuppressLint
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
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import java.io.IOException
import java.util.UUID
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import qurbpay.simulation.PhoneCodec

/** The shop's device across the counter. It has internet and no keys, so it is only trusted to carry messages. */
interface Shop {
    /** Null if no shop answered. Nothing has been sent then. */
    suspend fun connect(): ShopConnection?
}

interface ShopConnection : AutoCloseable {
    /** Hands over one message and waits for one answer. Null means that nobody knows whether it reached the bank. */
    suspend fun exchange(text: String): String?
}

enum class BluetoothState { UNSUPPORTED, NOT_ALLOWED, OFF, READY }

/** Only names. Versions that do not know them are turned away by [bluetoothState]. */
@SuppressLint("InlinedApi")
val bluetoothPermissions = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

/** Older versions would also need the location permission, which a demo is not worth. */
fun Context.bluetoothState(): BluetoothState {
    val adapter = getSystemService(BluetoothManager::class.java)?.adapter
    return when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || adapter == null -> BluetoothState.UNSUPPORTED
        bluetoothPermissions.any { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED } ->
            BluetoothState.NOT_ALLOWED
        !adapter.isEnabled -> BluetoothState.OFF
        else -> BluetoothState.READY
    }
}

/** Finds the demo shop by Bluetooth Low Energy, without pairing. Any device nearby could pose as the shop. */
@SuppressLint("MissingPermission")
class BluetoothShop(private val context: Context) : Shop {
    override suspend fun connect(): ShopConnection? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || context.bluetoothState() != BluetoothState.READY) return null
        var connection: GattConnection? = null
        var isReady = false
        try {
            withTimeoutOrNull(SEARCH_TIME) {
                val device = find()
                // A first connection attempt sometimes fails for no visible reason.
                for (attempt in 1..2) {
                    val candidate = GattConnection(context, device)
                    connection = candidate
                    try {
                        candidate.prepare()
                        isReady = true
                        break
                    } catch (_: IOException) {
                        candidate.close()
                    }
                }
            }
        } catch (_: IOException) {
            // The search could not start, for example because Bluetooth was just turned off.
        } finally {
            if (!isReady) connection?.close()
        }
        return connection.takeIf { isReady }
    }

    private suspend fun find(): BluetoothDevice = callbackFlow {
        val scanner = context.getSystemService(BluetoothManager::class.java).adapter.bluetoothLeScanner
            ?: throw IOException("Bluetooth is off")
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                trySend(result.device)
            }

            override fun onScanFailed(errorCode: Int) {
                close(IOException("search failed: $errorCode"))
            }
        }
        scanner.startScan(
            listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()),
            ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
            callback,
        )
        awaitClose { scanner.stopScan(callback) }
    }.first()

    private companion object {
        val SEARCH_TIME = 15.seconds
    }
}

// Also in simulator/shop/shop.py.
private val SERVICE = UUID.fromString("7b1d0001-5f0a-4c57-9d5e-51b2a7c0e3f4")
private val TO_BANK = UUID.fromString("7b1d0002-5f0a-4c57-9d5e-51b2a7c0e3f4")
private val TO_PHONE = UUID.fromString("7b1d0003-5f0a-4c57-9d5e-51b2a7c0e3f4")

/** Defined by the Bluetooth standard. Writing to it turns on notifications. */
private val NOTIFICATION_SWITCH = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

@SuppressLint("MissingPermission")
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class GattConnection(context: Context, device: BluetoothDevice) : ShopConnection {
    private enum class Step { CONNECTED, SIZE_SET, SERVICES_FOUND, LISTENING, WRITTEN }

    private val steps = Channel<Step>(Channel.UNLIMITED)
    private val answers = Channel<ByteArray>(capacity = 4)

    private val callback = object : BluetoothGattCallback() {
        private fun done(step: Step, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) steps.trySend(step) else fail("$step failed: $status")
        }

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) done(Step.CONNECTED, status) else fail("disconnected: $status")
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (mtu >= PhoneCodec.MAX_CHARS + PACKET_OVERHEAD) done(Step.SIZE_SET, status) else fail("packets too small: $mtu")
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) = done(Step.SERVICES_FOUND, status)

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) =
            done(Step.LISTENING, status)

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) =
            done(Step.WRITTEN, status)

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            if (characteristic.uuid == TO_PHONE && value.size <= PhoneCodec.MAX_CHARS) answers.trySend(value)
        }
    }

    /** The replacement exists only in the newest Android versions. */
    @Suppress("DEPRECATION")
    private val gatt: BluetoothGatt? = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)

    private fun fail(reason: String) {
        steps.close(IOException(reason))
        answers.close()
    }

    /** Skips steps that Android repeats on its own. */
    private suspend fun await(step: Step) {
        do {
            val next = steps.receive()
        } while (next != step)
    }

    private fun require(started: Boolean) {
        if (!started) throw IOException("Bluetooth refused a step")
    }

    suspend fun prepare() {
        val gatt = gatt ?: throw IOException("Bluetooth is off")
        await(Step.CONNECTED)
        require(gatt.requestMtu(PACKET_SIZE))
        await(Step.SIZE_SET)
        require(gatt.discoverServices())
        await(Step.SERVICES_FOUND)
        val toPhone = characteristic(TO_PHONE)
        val switch = toPhone.getDescriptor(NOTIFICATION_SWITCH) ?: throw IOException("not a demo shop")
        characteristic(TO_BANK)
        require(gatt.setCharacteristicNotification(toPhone, true))
        val status = gatt.writeDescriptor(switch, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        require(status == BluetoothStatusCodes.SUCCESS)
        await(Step.LISTENING)
    }

    private fun characteristic(uuid: UUID) =
        gatt?.getService(SERVICE)?.getCharacteristic(uuid) ?: throw IOException("not a demo shop")

    override suspend fun exchange(text: String): String? = withTimeoutOrNull(ANSWER_TIME) {
        try {
            val bytes = text.toByteArray(Charsets.US_ASCII)
            val type = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            require(gatt?.writeCharacteristic(characteristic(TO_BANK), bytes, type) == BluetoothStatusCodes.SUCCESS)
            answers.receiveCatching().getOrNull()?.toString(Charsets.US_ASCII)
        } catch (_: IOException) {
            null
        }
    }

    override fun close() {
        gatt?.disconnect()
        gatt?.close()
    }

    private companion object {
        const val PACKET_SIZE = 247
        const val PACKET_OVERHEAD = 3
        val ANSWER_TIME = 10.seconds
    }
}
