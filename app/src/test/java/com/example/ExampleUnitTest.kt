package com.example

import com.example.data.KistGuardValidators
import com.example.data.PolicyStatus
import com.example.data.RetailerGenerators
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
