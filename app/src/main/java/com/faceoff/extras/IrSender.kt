package com.faceoff.extras

import android.content.Context
import android.hardware.ConsumerIrManager
import android.util.Log
import com.faceoff.core.IrCode
import java.util.concurrent.Executors

/** The phone's infrared lamp, where there is one. Light goes one way: it can never know whether anything heard it. */
class IrSender(context: Context) {
    private val lamp = context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
    private val line = Executors.newSingleThreadExecutor { Thread(it, "infrared").apply { isDaemon = true } }
    val there: Boolean = runCatching { lamp?.hasIrEmitter() == true }.getOrDefault(false)

    /** Sends off the main thread, one code after another. [onFail] runs there too, when the phone refuses. */
    fun send(code: IrCode, onFail: () -> Unit = {}) {
        if (!there) return onFail()
        line.execute { try { lamp!!.transmit(code.hz, code.pattern) } catch (e: RuntimeException) { Log.w("IrSender", "transmit", e); onFail() } }
    }
}
