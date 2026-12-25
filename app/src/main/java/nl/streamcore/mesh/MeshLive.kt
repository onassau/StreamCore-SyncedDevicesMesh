package nl.streamcore.mesh

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Why a device does not take part, so Core can say what helps. */
internal enum class LiveRefusal { UPDATE, CONSENT, AWAY }
internal enum class LiveEventType { CONNECTED, DISCONNECTED, DATA, REFUSED }
/** [inbound]: the other device opened the room. [data] is opaque: this app never reads or logs it. */
internal class LiveEvent(val type: LiveEventType, val room: String, val peer: String, val inbound: Boolean,
    val data: ByteArray? = null, val refusal: LiveRefusal? = null)

/** SCL1: a lasting channel over one mutually pinned TLS session. The device that opened the room
 * connects; frames are length-prefixed, an empty frame only shows that the other side is there. */
internal object LiveProtocol {
    const val MAGIC = 0x53434c31
    const val VERSION = 1
    const val MAX_FRAME = 48 * 1024
    const val PING_MS = 4_000L
    /** Three missed signs of life: the connection is gone, whatever TCP still believes. */
    const val TIMEOUT_MS = 12_000
    private const val OK = 0
    private const val NOT_ALLOWED = 1
    private const val AWAY = 2

    /** Null when accepted. Earlier versions end the connection properly without an answer. A TLS alert or a
     * lost connection says nothing about the version: a device that no longer trusts this one also ends here. */
    fun open(input: DataInputStream, output: DataOutputStream, room: String): LiveRefusal? {
        output.writeInt(MAGIC); output.writeByte(VERSION); output.write(bytes(room)); output.flush()
        val magic = try { input.readInt() } catch (_: EOFException) { return LiveRefusal.UPDATE }
        require(magic == MAGIC)
        if (input.readUnsignedByte() != VERSION) return LiveRefusal.UPDATE
        return when (input.readUnsignedByte()) { OK -> null; NOT_ALLOWED -> LiveRefusal.CONSENT; AWAY -> LiveRefusal.AWAY; else -> throw IOException("Unknown answer") }
    }
    /** After the magic number. Returns the room, or null when it ends here. */
    fun accept(input: DataInputStream, output: DataOutputStream, answer: (String) -> LiveRefusal?): String? {
        val version = input.readUnsignedByte()
        val room = if (version == VERSION) room(ByteArray(16).also { input.readFully(it) }) else null
        val refusal = room?.let(answer)
        output.writeInt(MAGIC); output.writeByte(VERSION)
        output.writeByte(when (refusal) { null -> OK; LiveRefusal.AWAY -> AWAY; else -> NOT_ALLOWED }); output.flush()
        return room.takeIf { refusal == null }
    }
    fun write(output: DataOutputStream, frame: ByteArray) {
        require(frame.size <= MAX_FRAME); output.writeInt(frame.size); output.write(frame); output.flush()
    }
    fun read(input: DataInputStream): ByteArray {
        val size = input.readInt(); if (size !in 0..MAX_FRAME) throw IOException("Frame size")
        return ByteArray(size).also { input.readFully(it) }
    }
    private fun bytes(room: String) = UUID.fromString(room).let { ByteBuffer.allocate(16).putLong(it.mostSignificantBits).putLong(it.leastSignificantBits).array() }
    private fun room(value: ByteArray) = ByteBuffer.wrap(value).let { UUID(it.long, it.long).toString() }
}

/** Rooms and channels of this device. At most one own room; every paired device can have one
 * channel into it, and one channel from a room of its own. Everything is bounded and in memory. */
internal class LiveHub(private val clock: () -> Long = { System.nanoTime() / 1_000_000 }, private val invited: (String) -> Unit = {},
    private val changed: () -> Unit = {}) {
    data class Room(val id: String, val targets: Set<String>, val openedAt: Long)
    inner class Channel(val room: String, val peer: String, val inbound: Boolean, private val end: () -> Unit) {
        internal val since = clock()
        internal val out = LinkedBlockingDeque<ByteArray>(QUEUE)
        @Volatile internal var open = true
        fun close() { open = false; out.offer(LAST); runCatching(end) }
        /** What was already sent still leaves before the connection ends. */
        fun finish() { if (!out.offer(LAST)) close() }
    }
    private val lock = Any()
    private var listener: ((LiveEvent) -> Unit)? = null
    private var detachedAt = clock()
    private var room: Room? = null
    private val refusedAt = mutableMapOf<String, Long>()
    private val channels = mutableListOf<Channel>()
    /** What a guest already received while its StreamCore was not on screen. */
    private val waiting = ArrayDeque<LiveEvent>()

    /** Rooms that ended because nobody opened StreamCore here; they do not ring twice. */
    private val missed = LinkedHashSet<String>()
    private val rung = LinkedHashSet<String>()

    fun attach(next: (LiveEvent) -> Unit) = synchronized(lock) {
        listener = next; missed.clear(); rung.clear()
        // Current connections first, then what arrived in the meantime, in order.
        channels.filter { c -> waiting.none { it.type == LiveEventType.CONNECTED && it.room == c.room && it.peer == c.peer } }
            .forEach { deliver(LiveEvent(LiveEventType.CONNECTED, it.room, it.peer, it.inbound)) }
        while (waiting.isNotEmpty() && listener != null) deliver(waiting.removeFirst())
    }
    fun detach(): Unit = synchronized(lock) { if (listener != null) { listener = null; detachedAt = clock() } }
    val attached get() = synchronized(lock) { listener != null }

    fun open(id: String, targets: Set<String>) {
        val old = synchronized(lock) {
            room.also { room = Room(id, targets.toSet(), clock()); refusedAt.clear() }?.takeIf { it.id != id }
        }
        if (old != null) closeAll { !it.inbound && it.room == old.id }
        closeAll { !it.inbound && it.peer !in targets }
        changed()
    }
    /** Ends own and joined rooms with this name. */
    fun close(id: String) {
        synchronized(lock) { if (room?.id == id) room = null; waiting.removeAll { it.room == id } }
        synchronized(lock) { channels.filter { it.room == id } }.forEach { it.finish() }
    }
    fun send(id: String, peer: String, frame: ByteArray): Boolean {
        require(frame.size in 1..LiveProtocol.MAX_FRAME)
        val channel = synchronized(lock) { channels.firstOrNull { it.room == id && it.peer == peer && it.open } } ?: return false
        if (channel.out.offer(frame)) return true
        // A peer that no longer reads gets a fresh start with a complete state instead of gaps.
        channel.close(); return false
    }
    /** Own room for a connection that was just made to [peer], unless it is already connected. */
    fun wanted(peer: String): String? = synchronized(lock) {
        room?.takeIf { peer in it.targets && channels.none { c -> !c.inbound && c.peer == peer } && refusedAt[peer]?.let { at -> clock() - at < REFUSED_MS } != true }?.id
    }
    /** Devices to look for now. A room without StreamCore on screen ends after a short grace. */
    fun searching(): Set<String> {
        val expired = synchronized(lock) {
            val now = clock()
            if (listener != null) emptyList() else {
                val unseen = channels.filter { it.inbound && now - maxOf(detachedAt, it.since) > INVITE_MS }.map { it.room }
                missed += unseen; while (missed.size > 32) missed.remove(missed.first())
                (listOfNotNull(room?.id?.takeIf { now - detachedAt > GRACE_MS }) + unseen).distinct()
            }
        }
        expired.forEach(::close)
        return synchronized(lock) { room?.targets.orEmpty().filter { wanted(it) != null }.toSet() }
    }
    /** True for the first two minutes after opening or losing a connection: look often. */
    fun eager() = synchronized(lock) { room?.let { clock() - it.openedAt < 120_000 } == true }
    fun drop(peer: String) = closeAll { it.peer == peer }
    fun stop() = closeAll { true }
    private fun closeAll(which: (Channel) -> Boolean) = synchronized(lock) { channels.filter(which) }.forEach { it.close() }

    private fun deliver(event: LiveEvent) {
        val overflow = synchronized(lock) {
            val target = listener
            if (target != null) { if (runCatching { target(event) }.isSuccess) return; listener = null; detachedAt = clock() }
            when (event.type) {
                LiveEventType.DISCONNECTED -> waiting.removeAll { it.room == event.room && it.peer == event.peer }
                LiveEventType.REFUSED -> Unit
                else -> waiting.addLast(event)
            }
            if (waiting.size > QUEUE) { waiting.clear(); channels.toList() } else emptyList()
        }
        overflow.forEach { it.close() }
    }

    /** Host side of a fresh session. False when no room wants this device; the session is unused then. */
    fun host(peer: String, input: InputStream, output: OutputStream, check: () -> Unit, live: () -> Unit, end: () -> Unit): Boolean {
        val id = wanted(peer) ?: return false
        val source = DataInputStream(input); val sink = DataOutputStream(output.buffered(8192))
        val refusal = LiveProtocol.open(source, sink, id)
        if (refusal != null) {
            synchronized(lock) { refusedAt[peer] = clock() }
            deliver(LiveEvent(LiveEventType.REFUSED, id, peer, false, refusal = refusal)); return true
        }
        run(Channel(id, peer, false, end), source, sink, check, live); return true
    }
    /** Guest side, after the magic number was read. */
    fun guest(peer: String, input: InputStream, output: OutputStream, allowed: Boolean, check: () -> Unit, live: () -> Unit, end: () -> Unit) {
        val source = DataInputStream(input); val sink = DataOutputStream(output.buffered(8192))
        val id = LiveProtocol.accept(source, sink) { room ->
            if (!allowed) LiveRefusal.CONSENT else if (synchronized(lock) { listener == null && room in missed }) LiveRefusal.AWAY else null
        } ?: return
        run(Channel(id, peer, true, end), source, sink, check, live)
    }
    private fun run(channel: Channel, input: DataInputStream, output: DataOutputStream, check: () -> Unit, live: () -> Unit) {
        // First: a channel that cannot be kept must never count as connected.
        live()
        // The newest connection wins: the old one may be dead without either side knowing it yet.
        val old = synchronized(lock) { channels.filter { it.peer == channel.peer && it.inbound == channel.inbound } }
        old.forEach { it.close(); remove(it) }
        val admitted = synchronized(lock) {
            val wanted = channel.inbound || room?.id == channel.room
            (wanted && channels.size < MAX_CHANNELS).also { if (it) channels += channel }
        }
        if (!admitted) return
        deliver(LiveEvent(LiveEventType.CONNECTED, channel.room, channel.peer, channel.inbound))
        if (channel.inbound && synchronized(lock) { listener == null && rung.add(channel.room) }) runCatching { invited(channel.peer) }
        val writer = thread(name = "mesh-live-send", isDaemon = true) {
            try {
                while (channel.open) {
                    val frame = channel.out.poll(LiveProtocol.PING_MS, TimeUnit.MILLISECONDS)
                    check(); if (!channel.open || frame === LAST) break
                    LiveProtocol.write(output, frame ?: ByteArray(0))
                }
            } catch (_: Exception) { } finally { channel.close() }
        }
        try {
            while (channel.open) {
                val frame = LiveProtocol.read(input); check()
                if (frame.isNotEmpty()) deliver(LiveEvent(LiveEventType.DATA, channel.room, channel.peer, channel.inbound, frame))
            }
        } catch (_: IOException) { } finally { channel.close(); writer.interrupt(); remove(channel) }
    }
    private fun remove(channel: Channel) {
        val gone = synchronized(lock) {
            channels.remove(channel).also { if (it && room?.id == channel.room) room = room?.copy(openedAt = clock()) }
        }
        if (gone) { deliver(LiveEvent(LiveEventType.DISCONNECTED, channel.room, channel.peer, channel.inbound)); changed() }
    }
    internal companion object {
        private val LAST = ByteArray(0)
        const val QUEUE = 64
        const val MAX_CHANNELS = 8
        const val GRACE_MS = 60_000L
        const val INVITE_MS = 150_000L
        const val REFUSED_MS = 30_000L
    }
}
