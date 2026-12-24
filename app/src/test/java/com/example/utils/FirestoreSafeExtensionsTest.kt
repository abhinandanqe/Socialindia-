package com.example.utils

import com.google.firebase.Timestamp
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
}
