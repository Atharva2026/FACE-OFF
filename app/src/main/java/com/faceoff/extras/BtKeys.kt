package com.faceoff.extras

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

/**
 * Makes the phone a small Bluetooth keyboard, so a laptop needs nothing installed. It only ever presses the keys in
 * [Key]. Some makers switch this part of Android off, and then it says so.
 */
@SuppressLint("MissingPermission")                       // start() checks it, and every call after it is guarded
class BtKeys(private val context: Context) {
    enum class State { IDLE, NEEDS_PERMISSION, OFF, NOT_HERE, STARTING, READY, CONNECTING, CONNECTED }
    enum class Key(val code: Int) { NEXT(0x4F), BACK(0x50), PLAY(0x2C), ENTER(0x28) }        // right, left, space, enter

    var state by mutableStateOf(State.IDLE); private set
    var host by mutableStateOf<String?>(null); private set

    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val main = ContextCompat.getMainExecutor(context)
    private var keyboard: BluetoothHidDevice? = null
    private var laptop: BluetoothDevice? = null
    private var turn = 0

    fun start() {
        if (state == State.STARTING || state == State.READY || state == State.CONNECTING || state == State.CONNECTED) return
        val a = adapter
        state = when { a == null -> State.NOT_HERE; !allowed(context) -> State.NEEDS_PERMISSION; !guard(false) { a.isEnabled } -> State.OFF; else -> State.STARTING }
        if (state != State.STARTING) return
        val mine = ++turn
        val asked = guard(false) { a!!.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) { main.execute { if (mine == turn) register(proxy as BluetoothHidDevice, mine) else guard(Unit) { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy) } } }
            override fun onServiceDisconnected(profile: Int) { main.execute { if (mine == turn) { keyboard = null; laptop = null; host = null; state = State.IDLE } } }
        }, BluetoothProfile.HID_DEVICE) }
        if (!asked) { state = State.NOT_HERE; return }
        // A phone with this part switched off often just stays silent.
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (mine == turn && state == State.STARTING) { stop(); state = State.NOT_HERE } }, 5000)
    }

    private fun register(k: BluetoothHidDevice, mine: Int) {
        keyboard = k
        val about = BluetoothHidDeviceAppSdpSettings("FaceOff", "Keys pressed by a movement", "FaceOff", BluetoothHidDevice.SUBCLASS1_KEYBOARD, KEYBOARD)
        val ok = guard(false) { k.registerApp(about, null, null, main, object : BluetoothHidDevice.Callback() {
            override fun onAppStatusChanged(device: BluetoothDevice?, registered: Boolean) {
                if (mine != turn) return
                Log.i(TAG, "keyboard registered: $registered")
                if (registered) { if (state == State.STARTING) state = State.READY } else if (state != State.STARTING) stop()          // Android took it back, often because the app was hidden
            }
            override fun onConnectionStateChanged(device: BluetoothDevice, now: Int) {
                if (mine != turn) return
                when (now) {
                    BluetoothProfile.STATE_CONNECTED -> { laptop = device; host = name(device); state = State.CONNECTED }
                    BluetoothProfile.STATE_CONNECTING -> if (state != State.CONNECTED) { host = name(device); state = State.CONNECTING }
                    BluetoothProfile.STATE_DISCONNECTED -> if (laptop == null || laptop == device) { laptop = null; host = null; state = State.READY }
                }
            }
            override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, size: Int) { guard(false) { k.replyReport(device, type, id, ByteArray(8)) } }
        }) }
        if (!ok) { stop(); state = State.NOT_HERE }
    }

    /** Computers this phone has been paired with in Android's own settings. */
    fun computers(): List<BluetoothDevice> = if (!allowed(context)) emptyList() else guard(emptyList()) { adapter?.bondedDevices.orEmpty().filter { it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.COMPUTER } }
    fun name(d: BluetoothDevice): String = guard(null) { d.name } ?: "Computer"
    fun connect(d: BluetoothDevice) { if (state != State.READY) return; state = State.CONNECTING; host = name(d); val mine = turn
        if (!guard(false) { keyboard?.connect(d) == true }) { state = State.READY; host = null; return }
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (mine == turn && state == State.CONNECTING) { guard(false) { keyboard?.disconnect(d) == true }; state = State.READY; host = null } }, 12_000) }

    /** Down and up again. False when there is nobody to press it for. */
    fun press(key: Key): Boolean {
        val k = keyboard ?: return false; val d = laptop ?: return false
        val down = guard(false) { k.sendReport(d, REPORT, ByteArray(8).also { it[2] = key.code.toByte() }) }
        val up = guard(false) { k.sendReport(d, REPORT, ByteArray(8)) }                       // always let go, or the key repeats for ever
        return down && up
    }

    fun stop() {
        turn++; val k = keyboard
        if (k != null) { laptop?.let { d -> guard(false) { k.disconnect(d) } }; guard(false) { k.unregisterApp() }; guard(Unit) { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, k) } }
        keyboard = null; laptop = null; host = null; state = State.IDLE
    }

    private fun <T> guard(or: T, block: () -> T): T = try { block() } catch (e: RuntimeException) { Log.w(TAG, "bluetooth", e); or }      // permission taken away, or the service died

    companion object {
        private const val TAG = "BtKeys"; private const val REPORT = 1
        val PERMISSIONS: Array<String> = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE) else emptyArray()
        fun allowed(context: Context) = PERMISSIONS.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

        /** The standard eight-byte keyboard, as every computer knows it. */
        private val KEYBOARD = intArrayOf(
            0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, REPORT, 0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
            0x95, 0x01, 0x75, 0x08, 0x81, 0x01, 0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81, 0x00, 0xC0,
        ).map { it.toByte() }.toByteArray()
    }
}
