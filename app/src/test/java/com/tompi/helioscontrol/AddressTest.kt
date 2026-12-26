package com.tompi.helioscontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AddressTest {
    @Test
    fun parsesValidAddresses() {
        assertEquals(Address("192.168.1.50", 502), Address.parse(" 192.168.1.50 "))
        assertEquals(Address("10.0.2.2", 5502), Address.parse("10.0.2.2:5502"))
        assertEquals(Address("helios.local"), Address.parse("helios.local"))
    }

    @Test
    fun rejectsInvalidAddresses() {
        for (text in listOf("", "192.168.1", "192.168.1.256", "1.2.3.4:0", "1.2.3.4:x", "http://1.2.3.4", "a b")) {
            assertNull(text, Address.parse(text))
        }
    }
}
