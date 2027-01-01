package com.example.utils

import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Date

class FirestoreSafeExtensionsTest {

    @Test
    fun `coerceTimestampMillis handles Number, Timestamp, Date, String, Map, and invalid values without throwing`() {
        assertEquals(1700000000000L, coerceTimestampMillis(1700000000000L))
        assertEquals(42L, coerceTimestampMillis(42))
        assertEquals(1700000000500L, coerceTimestampMillis(Timestamp(1700000000L, 500_000_000)))
        assertEquals(1700000001234L, coerceTimestampMillis(Date(1700000001234L)))
        assertEquals(1700000002000L, coerceTimestampMillis("1700000002000"))
        assertEquals(1700000003250L, coerceTimestampMillis(mapOf("seconds" to 1700000003L, "nanoseconds" to 250_000_000L)))
        assertEquals(1700000004100L, coerceTimestampMillis(mapOf("_seconds" to 1700000004, "_nanoseconds" to 100_000_000)))
        assertNull(coerceTimestampMillis(null))
        assertNull(coerceTimestampMillis("not-a-number"))
        assertNull(coerceTimestampMillis(true))
        assertNull(coerceTimestampMillis(listOf(1, 2, 3)))
    }

    @Test
    fun `resolveVerifiedAuthUid prefers live FirebaseAuth UID and rejects signed-out or anonymous`() {
        assertEquals("auth_uid_123", resolveVerifiedAuthUid("stale_cached_uid", "auth_uid_123"))
        assertEquals("auth_uid_123", resolveVerifiedAuthUid("", " auth_uid_123 "))
        assertEquals("", resolveVerifiedAuthUid("stale_cached_uid", null))
        assertEquals("", resolveVerifiedAuthUid("stale_cached_uid", ""))
        assertEquals("", resolveVerifiedAuthUid("cached", "anonymous_user"))
    }

    @Test
    fun `safeFirestoreOrNull isolates PERMISSION_DENIED inside supervisorScope without failing siblings`() {
        runBlocking {
            val captured = mutableListOf<String>()
            val (denied, ok) = supervisorScope {
                val failing = async {
                    safeFirestoreOrNull(onError = { captured.add(it.message.orEmpty()) }) {
                        throw IllegalStateException("PERMISSION_DENIED: Missing or insufficient permissions.")
                    }
                }
                val healthy = async {
                    safeFirestoreOrNull { "wallet_loaded" }
                }
                failing.await() to healthy.await()
            }
            assertNull(denied)
            assertEquals("wallet_loaded", ok)
            assertEquals(1, captured.size)
        }
    }

    @Test(expected = CancellationException::class)
    fun `safeFirestoreOrNull rethrows CancellationException`() {
        runBlocking {
            safeFirestoreOrNull {
                throw CancellationException("cancelled")
            }
        }
    }

    @Test
    fun `crashInfo copyable text includes appVersion and screenRoute diagnostics`() {
        val info = com.example.crash.CrashHandler.CrashInfo(
            exceptionName = "FirebaseFirestoreException",
            message = "PERMISSION_DENIED",
            fileName = "Status.java",
            lineNumber = 541,
            methodLocation = "io.grpc.Status.asException",
            threadName = "main",
            stackTrace = "trace",
            appVersion = "12.71.0 (Build 198)",
            screenRoute = "wallet"
        )
        val report = info.toCopyableText()
        assertEquals(true, report.contains("App Version: 12.71.0 (Build 198)"))
        assertEquals(true, report.contains("Screen: wallet"))
    }
}

