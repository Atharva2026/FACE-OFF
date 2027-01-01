package com.faceoff.extras

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import io.ktor.http.ContentType
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicInteger

/** One web page with one big button, served by this phone to phones on its hotspot. No internet needed. */
class Swarm {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = CrowdGate()
    private val ids = AtomicInteger()
    private var server: EmbeddedServer<*, *>? = null
    private var job: Job? = null

    /** null until the server is up, or when the phone is on no network. */
    var url by mutableStateOf<String?>(null); private set
    var phones by mutableIntStateOf(0); private set
    val needed: Int get() = gate.needed

    fun start(onRush: () -> Unit) {
        stop()
        job = scope.launch {
            val ip = localAddress() ?: return@launch
            try {
                gate.reset()
                server = embeddedServer(CIO, port = PORT, host = "0.0.0.0") {
                    install(WebSockets)
                    routing {
                        get("/") { call.respondText(PAGE, ContentType.Text.Html) }
                        webSocket("/tap") {
                            val id = ids.incrementAndGet()
                            gate.join(id); phones = gate.connected
                            try {
                                for (f in incoming) if (f is Frame.Text && gate.tap(id, SystemClock.elapsedRealtime())) onRush()
                            } finally { gate.leave(id); phones = gate.connected }
                        }
                    }
                }.also { it.start(wait = false) }
                url = "http://$ip:$PORT"
            } catch (e: Exception) { Log.w("Swarm", "server", e); url = null }
        }
    }

    fun stop() {
        val s = server; server = null; url = null; phones = 0
        job?.cancel(); job = null
        if (s != null) scope.launch { runCatching { s.stop(100, 400) } }
    }

    private fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
            .flatMap { n -> n.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { n.name to it.hostAddress } }
            // The phone's own hotspot first, then Wi-Fi.
            .minByOrNull { (name, _) -> when { name.startsWith("ap") || name.startsWith("swlan") || name == "wlan1" || name == "wlan2" -> 0; name.startsWith("wlan") -> 1; else -> 2 } }?.second
    }.getOrNull()

    companion object {
        private const val PORT = 8080

        /** Rows of dark squares. */
        fun qr(text: String): List<BooleanArray> {
            val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
            return List(m.height) { y -> BooleanArray(m.width) { x -> m.get(x, y) } }
        }

        private val PAGE = """<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,user-scalable=no">
<title>FaceOff</title><style>
html,body{margin:0;height:100%;background:#ffb20f;font-family:system-ui,sans-serif;touch-action:manipulation;-webkit-user-select:none;user-select:none}
body{display:flex;flex-direction:column;align-items:center;justify-content:center;gap:7vmin;color:#26104a}
button{width:72vmin;height:72vmin;border-radius:50%;border:2.2vmin solid #26104a;background:#e5156b;color:#fff4d6;font:900 17vmin system-ui;box-shadow:0 5vmin 0 #26104a;-webkit-tap-highlight-color:transparent}
button:active{transform:translateY(4vmin);box-shadow:0 1vmin 0 #26104a}button:disabled{background:#8a7a9c}p{font-size:5.4vmin;font-weight:700;margin:0;text-align:center;padding:0 6vmin}
</style><button id="b" disabled>JUMP</button><p id="p" role="status">Connecting</p><script>
var b=document.getElementById('b'),p=document.getElementById('p'),s;
function go(){s=new WebSocket('ws://'+location.host+'/tap');s.onopen=function(){b.disabled=false;p.textContent='Tap together with everyone else'};
s.onclose=function(){b.disabled=true;p.textContent='Lost the phone. Trying again';setTimeout(go,1200)}}
b.addEventListener('pointerdown',function(){if(s&&s.readyState===1){s.send('t');if(navigator.vibrate)navigator.vibrate(30)}});go();
</script></html>"""
    }
}
