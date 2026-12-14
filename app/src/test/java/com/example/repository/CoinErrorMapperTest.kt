package com.example.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CoinErrorMapperTest {

    @Test
    fun unauthenticatedMapsToFriendlySignInPrompt() {
        val msg = CoinErrorMapper.classify("sendGiftOrTip", "UNAUTHENTICATED", "Auth required")
        assertEquals("Please log in again", msg)
    }

    @Test
    fun unavailableOrNetworkMapsToNoInternet() {
        val msg = CoinErrorMapper.classify("spinWheel", "UNAVAILABLE", "Unable to resolve host", isNetworkIssue = true)
        assertEquals("No internet connection. Please try again.", msg)
        assertFalse(msg.contains("404"))
    }

    @Test
    fun insufficientCoinsMapsToNotEnoughCoins() {
        val msg = CoinErrorMapper.classify("sendGiftOrTip", "FAILED_PRECONDITION", "Insufficient coins: need 50, have 10")
        assertEquals("Not enough coins", msg)
    }

    @Test
    fun notFoundNeverLeaksTechnical404ForGift() {
        val msg = CoinErrorMapper.classify("sendGiftOrTip", "NOT_FOUND", "HTTP 404 NOT_FOUND")
        assertEquals("Could not send the gift, please try again", msg)
        assertFalse(msg.contains("404"))
        assertFalse(msg.contains("Deploy"))
    }

    @Test
    fun spinDisabledMessageIsClean() {
        val msg = CoinErrorMapper.classify("spinWheel", "FAILED_PRECONDITION", "Lucky Spin Wheel is currently turned OFF by Admin")
        assertEquals("Lucky Spin Wheel is currently turned off by Admin.", msg)
    }
}
