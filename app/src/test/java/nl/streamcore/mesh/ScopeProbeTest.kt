package nl.streamcore.mesh

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class ScopeProbeTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun hkdfRfc5869Vector() {
        val key = ScopeProbe.hkdf(hex("000102030405060708090a0b0c"), ByteArray(22) { 0x0b },
            hex("f0f1f2f3f4f5f6f7f8f9"))
        assertArrayEquals(hex("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf"), key)
    }

    private fun exchange(different: Boolean, noOverlap: Boolean): Pair<ScopeProbeResult, ScopeProbeResult> {
        val aIn = PipedInputStream(8192)
        val bIn = PipedInputStream(8192)
        val aOut = PipedOutputStream(bIn)
        val bOut = PipedOutputStream(aIn)
        val worker = Executors.newFixedThreadPool(2)
        try {
            val a = worker.submit<ScopeProbeResult> {
                ScopeProbe.exchange(aIn, aOut, true, ScopeLabOffer.fixture(true)) {}
            }
            val b = worker.submit<ScopeProbeResult> {
                ScopeProbe.exchange(bIn, bOut, false, ScopeLabOffer.fixture(false, different, noOverlap)) {}
            }
            return a.get(3, TimeUnit.SECONDS) to b.get(3, TimeUnit.SECONDS)
        } finally {
            aIn.close(); bIn.close(); aOut.close(); bOut.close(); worker.shutdownNow()
        }
    }

    @Test fun overlappingItemsOnly() {
        val expected = ScopeProbeResult(true, 1)
        assertEquals(expected to expected, exchange(false, false))
    }
    @Test fun differentProviderBlocked() {
        val expected = ScopeProbeResult(false, 0)
        assertEquals(expected to expected, exchange(true, false))
    }
    @Test fun sameProviderNoOverlap() {
        val expected = ScopeProbeResult(true, 0)
        assertEquals(expected to expected, exchange(false, true))
    }
    @Test fun rejectsUnknownVersionBeforeReply() {
        val invalid = ByteArrayOutputStream().also { DataOutputStream(it).writeInt(0) }
        val response = ByteArrayOutputStream()
        assertTrue(runCatching {
            ScopeProbe.exchange(ByteArrayInputStream(invalid.toByteArray()), response, true, ScopeLabOffer.fixture(true)) {}
        }.isFailure)
        assertEquals(0, response.size())
    }
    @Test fun rejectsOversizedDuplicateAndTruncatedItems() {
        fun rejected(count: Int, bytes: ByteArray) {
            val encoded = ByteArrayOutputStream().also {
                DataOutputStream(it).apply { writeShort(count); write(bytes) }
            }
            assertTrue(runCatching {
                ScopeProbe.readItems(java.io.DataInputStream(ByteArrayInputStream(encoded.toByteArray())))
            }.isFailure)
        }
        rejected(129, byteArrayOf())
        rejected(2, ByteArray(64))
        rejected(1, ByteArray(31))
    }
    @Test fun revokedBeforeAnyBytes() {
        val response = ByteArrayOutputStream()
        assertTrue(runCatching {
            ScopeProbe.exchange(ByteArrayInputStream(byteArrayOf()), response, false, ScopeLabOffer.fixture(false)) { error("Revoked") }
        }.isFailure)
        assertEquals(0, response.size())
    }
}
