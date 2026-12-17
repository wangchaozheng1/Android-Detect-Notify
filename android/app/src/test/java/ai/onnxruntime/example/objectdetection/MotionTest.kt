package ai.onnxruntime.example.objectdetection

import org.junit.Assert.*
import org.junit.Test

class MotionTest {
    @Test fun bounds() {
        assertEquals("SERVO 90 300", Pulse(true,90,300).command)
        assertEquals("MOTOR 20 100", Pulse(false,20,100).command)
        for ((servo,v,t) in listOf(Triple(true,29,300),Triple(true,151,300),Triple(false,51,100),
                Triple(false,0,100),Triple(false,20,1001),Triple(true,90,99))) {
            assertTrue(runCatching { Pulse(servo,v,t) }.isFailure)
        }
    }
    @Test fun consecutiveOneShot() {
        val gate = Trigger(3)
        val hits = listOf(true,true,false,true,true,true,true,false,true,true,true)
        assertEquals(listOf(5),hits.indices.filter { gate.accept(hits[it]) })
    }
    @Test fun handshakeAndCloseStop() {
        val sent = mutableListOf<String>()
        val session = MotionSession(object: MotionPort {
            override fun exchange(request: String): String {
                sent += request.trim().split(" ",limit=3)[2]
                return SimPort().exchange(request)
            }
            override fun close() { sent += "CLOSED" }
        })
        val pulse = Pulse(false,20,100)
        assertTrue(runCatching { session.pulse(pulse) }.isFailure)
        session.connect()
        session.pulse(pulse)
        session.close()
        assertEquals(listOf("HELLO","STOP","MOTOR 20 100","STOP","CLOSED"),sent)
    }
    @Test fun rejectStaleResponse() {
        val session = MotionSession(object: MotionPort {
            override fun exchange(request: String) = "DN1 -1 OK\n"
            override fun close() {}
        })
        assertTrue(runCatching { session.connect() }.isFailure)
        assertTrue(runCatching { session.pulse(Pulse(true,90,300)) }.isFailure)
    }
    @Test fun specialtyShapes() {
        assertEquals(13,specialties.size)
        for (file in specialties.keys) {
            val o = Options(file=file)
            assertTrue(isBundled(file) && o.pipeline)
            assertFalse(o.copy(eco=true).pipeline)
            assertEquals(when(file) { "opt-road.onnx" -> 320; "opt-chess.onnx" -> 416; else -> 640 },o.stageSize)
        }
    }
}
