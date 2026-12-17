package ai.onnxruntime.example.objectdetection

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal data class Pulse(val servo: Boolean, val value: Int, val ms: Int) {
    init {
        require(ms in 100..1000)
        require(if (servo) value in 30..150 else value in 1..50)
    }
    val command get() = (if (servo) "SERVO" else "MOTOR") + " $value $ms"
}

internal class Trigger(private val required: Int) {
    private var count = 0
    private var fired = false
    fun accept(hit: Boolean): Boolean {
        if (!hit) count = 0 else count++
        if (fired || count < required) return false
        fired = true
        return true
    }
}

internal interface MotionPort : AutoCloseable {
    fun exchange(request: String): String
}

internal class MotionSession(private val port: MotionPort) : AutoCloseable {
    private var sequence = java.security.SecureRandom().nextInt(100000000)
    private var ready = false
    private fun send(command: String) {
        val id = ++sequence
        check(port.exchange("DN1 $id $command\n") == "DN1 $id OK\n") { "外设未正确应答" }
    }
    fun connect() {
        send("HELLO")
        send("STOP")
        ready = true
    }
    fun pulse(pulse: Pulse) {
        check(ready)
        send(pulse.command)
    }
    fun stop() = send("STOP")
    override fun close() {
        try { if (ready) stop() } finally { ready = false; port.close() }
    }
}

internal class SimPort : MotionPort {
    override fun exchange(request: String) = "DN1 " + request.split(' ')[1] + " OK\n"
    override fun close() {}
}

internal data class MotionState(val status: String = "未连接", val connected: Boolean = false,
    val busy: Boolean = false, val armed: Boolean = false, val usb: Boolean = false)

internal class MotionController : AutoCloseable {
    private val executor = Executors.newSingleThreadScheduledExecutor()
    private val flow = MutableStateFlow(MotionState())
    val state = flow.asStateFlow()
    private var session: MotionSession? = null // accessed only on executor
    private var epoch = 0L
    private var trigger: Trigger? = null
    private var next: Pulse? = null
    private var target = ""
    private var closed = false

    @Synchronized private fun current(id: Long) = !closed && id == epoch
    @Synchronized private fun publish(id: Long, state: MotionState) {
        if (current(id)) flow.value = state
    }
    private fun release() {
        val old = session
        session = null
        runCatching { old?.close() }
    }
    private fun failure(id: Long, e: Exception) {
        release()
        publish(id, MotionState("通信中断 · ${e.message?.take(60)}，请检查外设已停机"))
    }
    @Synchronized fun connect(usb: Boolean, open: () -> MotionPort) {
        if (closed || flow.value.busy || flow.value.connected) return
        val id = ++epoch
        flow.value = MotionState("握手中", busy = true, usb = usb)
        executor.execute {
            try {
                if (!current(id)) return@execute
                val link = MotionSession(open())
                session = link
                link.connect()
                publish(id, MotionState(if (usb) "USB 握手成功" else "模拟器就绪", true, usb = usb))
            } catch (e: Exception) { failure(id, e) }
        }
    }
    @Synchronized fun arm(pulse: Pulse, frames: Int, label: String) {
        val s = flow.value
        if (!s.connected || s.busy || s.armed || closed) return
        trigger = Trigger(frames.coerceIn(1,10))
        target = label
        next = pulse
        flow.value = s.copy(armed = true, status = "等待连续命中 · 仅执行一次")
    }
    @Synchronized fun observe(o: Options, boxes: List<OverlayDetection>, labels: List<String>, w: Int, h: Int, bite: Boolean) {
        if (trigger == null) return
        val rule = o.copy(target = target)
        frame(if (o.fishing) bite else boxes.count { rule.matches(it, labels, w, h) } >= o.minimum)
    }
    @Synchronized fun frame(hit: Boolean) {
        if (trigger?.accept(hit) == true) {
            trigger = null
            val p = next ?: return
            next = null
            flow.value = flow.value.copy(armed = false)
            runOnce(p)
        }
    }
    @Synchronized fun runOnce(pulse: Pulse) {
        val s = flow.value
        if (!s.connected || s.busy || s.armed || closed) return
        val id = ++epoch
        flow.value = s.copy(busy = true, status = "执行 ${pulse.command}")
        executor.execute {
            try {
                if (!current(id)) return@execute
                requireNotNull(session).pulse(pulse)
                if (current(id)) executor.schedule({
                    try {
                        if (current(id)) {
                            requireNotNull(session).stop()
                            publish(id, s.copy(status = "已停止 · ${pulse.command}"))
                        }
                    } catch (e: Exception) { failure(id, e) }
                }, pulse.ms.toLong(), TimeUnit.MILLISECONDS)
            } catch (e: Exception) { failure(id, e) }
        }
    }
    @Synchronized fun disconnect() {
        if (closed) return
        ++epoch
        trigger = null
        next = null
        flow.value = MotionState("已解除联动 · 请确认外设停机")
        executor.execute { release() }
    }
    @Synchronized override fun close() {
        if (closed) return
        disconnect()
        closed = true
        executor.shutdown()
    }
}
