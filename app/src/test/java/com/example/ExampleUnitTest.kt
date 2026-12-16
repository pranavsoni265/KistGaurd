package com.example

import com.example.data.CloudAccountState
import com.example.data.KistGuardValidators
import com.example.data.PolicyStatus
import com.example.data.RetailerGenerators
import com.example.dpc.OfflineUnlockCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun `generates valid activation keys and policy tokens`() {
        val key = RetailerGenerators.generateActivationKey()
        val token = RetailerGenerators.generatePolicyToken()
        assertTrue(key.matches(Regex("^KG-[A-Z0-9]{4}-[A-Z0-9]{4}$")))
        assertTrue(KistGuardValidators.isValidPolicyToken(token))
        assertFalse(KistGuardValidators.isValidPolicyToken("short_key"))
    }

    @Test
    fun `validates 15-digit IMEI and policy status parsing`() {
        assertTrue(RetailerGenerators.isValidImei15("356938035643809"))
        assertFalse(RetailerGenerators.isValidImei15("12345"))
        assertFalse(RetailerGenerators.isValidImei15("35693803564380A"))
        assertEquals(PolicyStatus.LOCKED, PolicyStatus.fromRaw("locked"))
        assertEquals(PolicyStatus.RELEASED, PolicyStatus.fromRaw("RELEASED"))
    }

    @Test
    fun `advances next due date cleanly by one month`() {
        assertEquals("2027-01-15", RetailerGenerators.formatDatePlusMonths("2026-12-15", 1))
    }

    @Test
    fun `tracks cloud sync readiness from Firebase Google Sign-In state`() {
        val signedOut = CloudAccountState()
        assertFalse(signedOut.isSignedIn)

        val signedIn = CloudAccountState(
            uid = "google_uid_123",
            email = "retailer@example.com",
            displayName = "Parth Telecom"
        )
        assertTrue(signedIn.isSignedIn)
    }

    @Test
    fun `verifies cryptographic offline lock and unlock PINs and past due check`() {
        val token = "tok_AbCdEfGhIjKlMnOpQrStUvWx1234"
        val key = "KG-ABCD-1234"
        val now = System.currentTimeMillis()
        val today = OfflineUnlockCodec.currentLocalDateString(now)
        val yesterday = OfflineUnlockCodec.previousLocalDateString(now)

        val unlockPinToday = OfflineUnlockCodec.generateOfflineUnlockCode(token, key, 2, today)
        val unlockPinYesterday = OfflineUnlockCodec.generateOfflineUnlockCode(token, key, 2, yesterday)
        val lockPinToday = OfflineUnlockCodec.generateOfflineLockCode(token, key, 2, today)

        assertEquals(8, unlockPinToday.length)
        assertEquals(8, lockPinToday.length)
        assertNotEquals(unlockPinToday, lockPinToday)

        val formatted = OfflineUnlockCodec.formatPinDisplay(unlockPinToday)
        assertTrue(OfflineUnlockCodec.verifyOfflineUnlockCode(token, key, 2, formatted, now))
        assertTrue(OfflineUnlockCodec.verifyOfflineUnlockCode(token, key, 2, unlockPinYesterday, now))
        assertFalse(OfflineUnlockCodec.verifyOfflineUnlockCode(token, key, 3, unlockPinToday, now))
        assertFalse(OfflineUnlockCodec.verifyOfflineUnlockCode(token, key, 2, lockPinToday, now))

        // Forward version tolerance when customer phone has no SIM/Wi-Fi and stays on older cached version
        val forwardUnlockPin = OfflineUnlockCodec.generateOfflineUnlockCode(token, key, 5, today)
        val forwardLockPin = OfflineUnlockCodec.generateOfflineLockCode(token, key, 5, today)
        assertTrue(OfflineUnlockCodec.verifyOfflineUnlockCode(token, key, 1, forwardUnlockPin, now))
        assertTrue(OfflineUnlockCodec.verifyOfflineLockCode(token, key, 1, forwardLockPin, now))

        assertTrue(OfflineUnlockCodec.verifyOfflineLockCode(token, key, 2, lockPinToday, now))
        assertFalse(OfflineUnlockCodec.verifyOfflineLockCode(token, key, 2, unlockPinToday, now))

        assertTrue(OfflineUnlockCodec.isDatePastDue("2020-01-01", now))
        assertFalse(OfflineUnlockCodec.isDatePastDue(today, now))
        assertFalse(OfflineUnlockCodec.isDatePastDue("2099-12-31", now))
    }

    @Test
    fun `validates and parses Enterprise FRP numeric Google User IDs`() {
        val raw = "103456789012345678901, 109876543210987654321\n103456789012345678901"
        assertFalse(KistGuardValidators.hasInvalidFrpEntries(raw))
        assertEquals(
            listOf("103456789012345678901", "109876543210987654321"),
            KistGuardValidators.parseFrpAccountIds(raw)
        )

        assertTrue(KistGuardValidators.hasInvalidFrpEntries("shop@gmail.com"))
        assertTrue(KistGuardValidators.hasInvalidFrpEntries("12345"))
        assertFalse(KistGuardValidators.hasInvalidFrpEntries(""))
    }
}
