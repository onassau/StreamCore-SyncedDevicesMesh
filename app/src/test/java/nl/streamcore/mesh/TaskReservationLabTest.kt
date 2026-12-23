package nl.streamcore.mesh

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class TaskReservationLabTest {
    private val a = "a".repeat(64)
    private val b = "b".repeat(64)
    private val task = ScopedLookup(ProviderItemScope("c".repeat(64), "d".repeat(64)),
        LookupKey("mesh-lab-task", MediaType.MOVIE, "Synthetic fixture common", 2020, "en"))

    @Test fun deterministicOwnerAndLocalEligibility() {
        assertEquals(a, TaskReservationLab.choose(a, b, true, true))
        assertEquals(a, TaskReservationLab.choose(b, a, true, true))
        assertEquals(b, TaskReservationLab.choose(a, b, false, true))
        assertNull(TaskReservationLab.choose(a, b, false, false))
    }

    private fun exchange(availableA: Boolean, availableB: Boolean, busyA: Boolean = false): Pair<LabTaskOutcome, LabTaskOutcome> {
        val aIn = PipedInputStream(8192)
        val bIn = PipedInputStream(8192)
        val aOut = PipedOutputStream(bIn)
        val bOut = PipedOutputStream(aIn)
        val workers = Executors.newFixedThreadPool(2)
        val local = TaskCoordinator()
        val remote = TaskCoordinator()
        val occupied = if (busyA) local.claim(task.taskId, a, 1, 1000) else null
        try {
            val one = workers.submit<LabTaskOutcome> {
                TaskReservationLab.exchange(DataInputStream(aIn), DataOutputStream(aOut), true, task, a, b,
                    availableA, local, { 10 }) {}
            }
            val two = workers.submit<LabTaskOutcome> {
                TaskReservationLab.exchange(DataInputStream(bIn), DataOutputStream(bOut), false, task, b, a,
                    availableB, remote, { 10 }) {}
            }
            val result = one.get(5, TimeUnit.SECONDS) to two.get(5, TimeUnit.SECONDS)
            assertEquals(if (busyA) TaskDecision.WAIT_FOR_PEER else TaskDecision.CLAIM_LOCAL,
                local.decide(task.taskId, 20, false, false, true))
            assertEquals(TaskDecision.CLAIM_LOCAL, remote.decide(task.taskId, 20, false, false, true))
            return result
        } finally {
            occupied?.let { local.release(it) }
            aIn.close(); bIn.close(); aOut.close(); bOut.close(); workers.shutdownNow()
        }
    }

    @Test fun bothAgreeAndRelease() {
        assertEquals(LabTaskOutcome.LOCAL to LabTaskOutcome.PEER, exchange(true, true))
        assertEquals(LabTaskOutcome.PEER to LabTaskOutcome.LOCAL, exchange(false, true))
        assertEquals(LabTaskOutcome.DEFERRED to LabTaskOutcome.DEFERRED, exchange(false, false))
        assertEquals(LabTaskOutcome.DEFERRED to LabTaskOutcome.DEFERRED, exchange(true, true, busyA = true))
    }
}
