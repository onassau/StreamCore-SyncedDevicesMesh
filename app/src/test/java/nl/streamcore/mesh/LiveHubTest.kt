package nl.streamcore.mesh

import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/** Two hubs over a real loopback connection; authentication belongs to the engine and is tested there. */
class LiveHubTest {
    private val room = UUID.randomUUID().toString()
    private val clock = AtomicLong(1_000_000)
    private val sockets = CopyOnWriteArrayList<Socket>()
    private inner class Side {
        val events = CopyOnWriteArrayList<LiveEvent>(); val calls = CopyOnWriteArrayList<String>(); val trusted = AtomicBoolean(true)
        val hub = LiveHub({ clock.get() }, { calls += it })
        fun attach() = hub.attach { events += it }
        fun types() = events.map { it.type }
        fun data() = events.filter { it.type == LiveEventType.DATA }.map { String(it.data!!) }
    }
    private val host = Side(); private val guest = Side()
    private fun until(what: String = "Condition", condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < end) { if (condition()) return; Thread.sleep(5) }
        fail("$what not reached: host ${host.types()}, guest ${guest.types()}")
    }
    private fun connect(allowed: Boolean = true, old: Boolean = false): Socket {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val a = Socket(server.inetAddress, server.localPort); val b = server.accept(); sockets += a; sockets += b
            thread(isDaemon = true) { runCatching { host.hub.host("guest", a.getInputStream(), a.getOutputStream(), { check(host.trusted.get()) }, {}, a::close) }; a.close() }
            thread(isDaemon = true) { runCatching {
                assertEquals(LiveProtocol.MAGIC, java.io.DataInputStream(b.getInputStream()).readInt())
                if (!old) guest.hub.guest("host", b.getInputStream(), b.getOutputStream(), allowed, { check(guest.trusted.get()) }, {}, b::close)
            }; b.close() }
            return a
        }
    }
    @After fun close() { host.hub.stop(); guest.hub.stop(); sockets.forEach { it.close() } }

    @Test fun framesArriveOnceInOrderInBothDirections() {
        host.attach(); guest.attach(); host.hub.open(room, setOf("guest")); assertEquals(setOf("guest"), host.hub.searching())
        connect(); until { host.types() == listOf(LiveEventType.CONNECTED) && guest.types() == listOf(LiveEventType.CONNECTED) }
        assertTrue(guest.events[0].inbound); assertFalse(host.events[0].inbound); assertEquals(room, guest.events[0].room)
        assertTrue(host.hub.searching().isEmpty()); assertNull(host.hub.wanted("guest"))
        val large = ByteArray(LiveProtocol.MAX_FRAME) { it.toByte() }
        assertTrue(host.hub.send(room, "guest", large)); for (i in 1..40) { assertTrue(host.hub.send(room, "guest", "h$i".toByteArray())); assertTrue(guest.hub.send(room, "host", "g$i".toByteArray())) }
        until { guest.data().size == 41 && host.data().size == 40 }
        assertArrayEquals(large, guest.events[1].data); assertEquals((1..40).map { "h$it" }, guest.data().drop(1)); assertEquals((1..40).map { "g$it" }, host.data())
        assertFalse(host.hub.send(room, "other", large)); assertFalse(host.hub.send(UUID.randomUUID().toString(), "guest", large))
        assertThrows(IllegalArgumentException::class.java) { host.hub.send(room, "guest", ByteArray(LiveProtocol.MAX_FRAME + 1)) }
    }
    @Test fun aLostConnectionIsReportedAndSoughtAgain() {
        host.attach(); guest.attach(); host.hub.open(room, setOf("guest"))
        connect().also { until { guest.events.size == 1 && host.events.size == 1 } }.close()
        until { host.types().lastOrNull() == LiveEventType.DISCONNECTED && guest.types().lastOrNull() == LiveEventType.DISCONNECTED }
        assertEquals(setOf("guest"), host.hub.searching()); assertTrue(host.hub.eager())
        connect(); until { host.types().lastOrNull() == LiveEventType.CONNECTED && guest.types().lastOrNull() == LiveEventType.CONNECTED }
        host.hub.send(room, "guest", "bye".toByteArray()); host.hub.close(room); until { guest.data() == listOf("bye") }; until { guest.types().lastOrNull() == LiveEventType.DISCONNECTED }; assertTrue(host.hub.searching().isEmpty())
    }
    @Test fun theNewestConnectionReplacesAnOldOne() {
        host.attach(); guest.attach(); host.hub.open(room, setOf("guest")); connect(); until { host.events.size == 1 && guest.events.size == 1 }
        // The guest never noticed that the first connection was lost.
        host.hub.drop("guest"); until { host.types().lastOrNull() == LiveEventType.DISCONNECTED }; connect()
        until { host.types().count { it == LiveEventType.CONNECTED } == 2 && guest.types().count { it == LiveEventType.CONNECTED } == 2 }
        assertTrue(host.hub.send(room, "guest", "new".toByteArray())); until { guest.data() == listOf("new") }
    }
    @Test fun aBrokenConnectionIsNotAnOldVersion() {
        for (error in listOf(javax.net.ssl.SSLHandshakeException("alert"), java.net.SocketException("reset"))) {
            val input = java.io.DataInputStream(object : java.io.InputStream() { override fun read(): Int = throw error })
            assertSame(error, runCatching { LiveProtocol.open(input, java.io.DataOutputStream(java.io.ByteArrayOutputStream()), room) }.exceptionOrNull())
        }
    }
    @Test fun aChannelThatCannotBeKeptLeavesNothingBehind() {
        val hub = LiveHub(); val events = mutableListOf<LiveEvent>(); hub.attach { events += it }; hub.open(room, setOf("guest"))
        val answer = java.io.ByteArrayOutputStream().also { java.io.DataOutputStream(it).apply { writeInt(LiveProtocol.MAGIC); writeByte(LiveProtocol.VERSION); writeByte(0) } }.toByteArray()
        assertTrue(runCatching { hub.host("guest", answer.inputStream(), java.io.ByteArrayOutputStream(), {}, { throw IllegalStateException() }, {}) }.isFailure)
        assertTrue(events.isEmpty()); assertEquals(setOf("guest"), hub.searching())
    }
    @Test fun refusalsNameTheReasonAndPause() {
        host.attach(); host.hub.open(room, setOf("guest")); connect(old = true); until { host.events.size == 1 }
        assertEquals(LiveRefusal.UPDATE, host.events[0].refusal); assertNull(host.hub.wanted("guest")); assertTrue(host.hub.searching().isEmpty())
        clock.addAndGet(LiveHub.REFUSED_MS); assertEquals(room, host.hub.wanted("guest"))
        connect(allowed = false); until { host.events.size == 2 }; assertEquals(LiveRefusal.CONSENT, host.events[1].refusal); assertTrue(guest.events.isEmpty())
    }
    @Test fun anInvitationWaitsForAClosedAppAndRingsOnce() {
        host.attach(); host.hub.open(room, setOf("guest")); connect(); until { host.events.size == 1 }
        host.hub.send(room, "guest", "offer".toByteArray()); until { guest.calls == listOf("host") }; Thread.sleep(100)
        guest.attach(); assertEquals(listOf(LiveEventType.CONNECTED, LiveEventType.DATA), guest.types()); assertEquals(listOf("offer"), guest.data())
        // Another app in front for a moment: what arrives is kept, and the current connection is told again.
        guest.hub.detach(); host.hub.send(room, "guest", "later".toByteArray()); Thread.sleep(100); guest.attach()
        assertEquals(listOf("offer", "later"), guest.data()); assertEquals(LiveEventType.CONNECTED, guest.types()[2]); assertEquals(1, guest.calls.size)
    }
    @Test fun anUnansweredInvitationEndsWithoutRingingAgain() {
        host.attach(); host.hub.open(room, setOf("guest")); connect(); until { guest.calls.size == 1 }
        clock.addAndGet(LiveHub.INVITE_MS + 1); guest.hub.searching(); until { host.types().lastOrNull() == LiveEventType.DISCONNECTED }
        connect(); until { host.events.any { it.refusal == LiveRefusal.AWAY } }; assertEquals(1, guest.calls.size)
        guest.attach(); clock.addAndGet(LiveHub.REFUSED_MS); connect(); until { guest.types() == listOf(LiveEventType.CONNECTED) }
    }
    @Test fun aRoomEndsAfterItsAppHasLeft() {
        host.attach(); host.hub.open(room, setOf("guest")); host.hub.detach(); clock.addAndGet(LiveHub.GRACE_MS)
        assertEquals(setOf("guest"), host.hub.searching()); clock.addAndGet(1); assertTrue(host.hub.searching().isEmpty()); host.attach(); assertTrue(host.hub.searching().isEmpty())
    }
    @Test fun lostTrustEndsTheChannel() {
        host.attach(); guest.attach(); host.hub.open(room, setOf("guest")); connect(); until { guest.events.size == 1 && host.events.size == 1 }
        guest.trusted.set(false); host.hub.send(room, "guest", "secret".toByteArray())
        until { guest.types().lastOrNull() == LiveEventType.DISCONNECTED && host.types().lastOrNull() == LiveEventType.DISCONNECTED }; assertTrue(guest.data().isEmpty())
    }
    @Test fun aSilentDeviceDoesNotKeepUnboundedData() {
        host.attach(); host.hub.open(room, setOf("guest")); connect(); until { host.events.size == 1 }
        for (i in 0..LiveHub.QUEUE + 5) { host.hub.send(room, "guest", ByteArray(8)); Thread.sleep(2) }
        until { host.types().lastOrNull() == LiveEventType.DISCONNECTED }; guest.attach(); assertTrue(guest.data().size <= LiveHub.QUEUE)
    }
    @Test fun damagedFramesEndTheChannel() {
        host.attach(); guest.attach(); host.hub.open(room, setOf("guest")); val raw = connect(); until { guest.events.size == 1 && host.events.size == 1 }
        java.io.DataOutputStream(raw.getOutputStream()).apply { writeInt(LiveProtocol.MAX_FRAME + 1); flush() }
        until { guest.types().lastOrNull() == LiveEventType.DISCONNECTED }
    }
}
