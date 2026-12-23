package nl.streamcore.mesh

import android.os.*
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** An active Core-owned Binder session; no disk staging or background retries. */
internal object RealHostBridge {
    const val EXCHANGE = 91
    const val CHALLENGE = 201
    const val ANSWER = 202
    const val STAGED = 203
    private val active = AtomicReference<Session?>(null)
    fun current(): Session? = active.get()?.takeIf { it.live() }
    fun begin(s: Session): Boolean {
        val prior = active.get()
        if (prior != null && prior.live()) return false
        return active.compareAndSet(prior, s)
    }
    fun clear() { active.getAndSet(null)?.cancel() }
    fun finish(session: Session, result: RealResult?) {
        if (active.compareAndSet(session, null)) session.finish(result)
    }
    fun answer(uid: Int, data: Bundle) { current()?.answer(uid, data) }

    class Session(private val grant: MeshHostGrant, private val uid: Int, private val id: String,
        private val reply: Messenger) {
        private val deadline = SystemClock.elapsedRealtime() + 180_000L
        @Volatile private var canceled = false
        private data class Pending(val id: String, val value: CompletableFuture<Bundle>)
        private val pending = AtomicReference<Pending?>(null)
        private val taken = java.util.concurrent.atomic.AtomicBoolean(false)
        fun live() = !canceled && SystemClock.elapsedRealtime() < deadline && grant.authorized(uid)
        fun claim() = live() && taken.compareAndSet(false, true)
        fun announce() = reply.send(Message.obtain(null, STAGED).apply {
            data = Bundle().apply { putString("id", id); putInt("version", MeshIpcContract.VERSION) }
        })
        fun offer(key: ByteArray): RealOffer {
            check(live() && key.size == 32)
            val p = Pending(UUID.randomUUID().toString(), CompletableFuture())
            check(pending.compareAndSet(null, p))
            try {
                reply.send(Message.obtain(null, CHALLENGE).apply {
                    data = Bundle().apply {
                        putString("id", id); putString("challenge", p.id); putByteArray("key", key.copyOf())
                    }
                })
                val b = p.value.get(5, TimeUnit.SECONDS)
                check(live())
                require(b.getString("status") == "OK")
                return RealOffer(ProviderItemScope(requireNotNull(b.getString("providerToken")),
                    requireNotNull(b.getString("itemToken"))), MediaType.valueOf(requireNotNull(b.getString("kind"))),
                    b.getInt("year"), requireNotNull(b.getString("locale")), b.getString("namespace"), b.getString("externalId"))
            } finally { pending.compareAndSet(p, null) }
        }
        fun answer(sender: Int, b: Bundle) {
            if (sender != uid || !live() || b.getString("id") != id) return
            val p = pending.get() ?: return
            if (b.getString("challenge") == p.id) p.value.complete(b)
        }
        fun cancel() { canceled = true; pending.getAndSet(null)?.value?.cancel(true) }
        fun finish(result: RealResult?) {
            val valid = live()
            cancel()
            if (!valid) return
            runCatching { reply.send(Message.obtain(null, MeshIpcContract.RESPONSE).apply {
                data = Bundle().apply {
                    putString("id", id); putInt("version", MeshIpcContract.VERSION); putInt("operation", EXCHANGE)
                    putString("status", if (result == null) "FAILED" else if (!result.overlap) "NO_OVERLAP" else "OK")
                    result?.candidate?.let { fact ->
                        putString("namespace", fact.lookup.namespace); putString("externalId", fact.externalId)
                        putString("itemToken", fact.lookup.title)
                    }
                }
            }) }
        }
    }
}
