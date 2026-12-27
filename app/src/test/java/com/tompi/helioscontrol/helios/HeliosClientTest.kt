package com.tompi.helioscontrol.helios

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HeliosClientTest {
    private val device = FakeHelios()
    private val client = HeliosClient("127.0.0.1", device.port, timeoutMs = 1_000, retryDelayMs = 5)

    @After
    fun stop() = device.close()

    @Test
    fun readsWholeStateWithoutWriting() {
        val expected = HeliosReading(
            HeliosStatus(
                manual = false, level = 2, booster = Booster(running = false, remainingMinutes = 0, level = 4, minutes = 100),
                quiet = false, errorCode = 0, bypassOpen = false,
            ),
            Temperatures(outdoor = 5.3, supply = 18.9, extract = 21.4, exhaust = -1.5),
        )
        assertEquals(expected, client.readAll())
        assertEquals(emptyList<String>(), device.writes)
    }

    /** A bájtok a valódi készülékhez leírt v00104-példával egyeznek (a tranzakciószám kivételével). */
    @Test
    fun framesMatchDocumentedExample() {
        client.readAll()
        val index = device.requests.indexOfFirst { "76 30 30 31 30 34" in it }
        assertEquals("00 00 00 0F B4 10 00 01 00 04 08 76 30 30 31 30 34 00 00", device.requests[index].drop(6))
        assertEquals("00 00 00 06 B4 03 00 01 00 08", device.requests[index + 1].drop(6))
    }

    @Test
    fun missingSensorHasNoTemperature() {
        device.variables["v00104"] = "9999.0"
        assertNull(client.readTemperatures().outdoor)
    }

    @Test
    fun retriesTwiceAfterCollision() {
        device.collisions = 2
        assertEquals(2, client.readAll().status!!.level)
    }

    @Test
    fun givesUpAfterThirdCollision() {
        device.collisions = 3
        assertThrows(HeliosException::class.java) { client.readAll() }
    }

    @Test
    fun rejectsValuesOutsideRange() {
        device.variables["v00102"] = "7"
        assertThrows(HeliosException::class.java) { client.readAll() }
    }

    @Test
    fun unknownBypassDoesNotHideOtherValues() {
        device.variables.remove("v02119")
        val reading = client.readAll()
        assertNull(reading.status!!.bypassOpen)
        assertEquals(2, reading.status.level)
        assertEquals(5.3, reading.temperatures!!.outdoor!!, 0.0)
    }

    @Test
    fun settingLevelSwitchesToManualFirst() {
        val state = client.setLevel(3)
        assertEquals(listOf("v00101=1", "v00102=3"), device.writes)
        assertTrue(state.manual)
        assertEquals(3, state.level)
    }

    @Test
    fun temperaturesAreReadSeparately() {
        client.readTemperatures()
        assertEquals(listOf("v00104", "v00105", "v00107", "v00106"), device.names)

        device.names.clear()
        client.setLevel(3)
        assertEquals(emptyList<String>(), device.names.filter { it in "v00104".."v00107" })
    }

    @Test
    fun invalidLevelIsNeverSent() {
        for (level in listOf(-1, 5)) {
            assertThrows(IllegalArgumentException::class.java) { client.setLevel(level) }
        }
        assertEquals(emptyList<String>(), device.requests)
    }

    @Test
    fun reportsActualStateWhenWriteIsIgnored() {
        device.ignoreWrites = true
        assertEquals(2, client.setLevel(4).level)
    }

    @Test
    fun boosterIsConfiguredBeforeStart() {
        val booster = client.startBooster(level = 3, minutes = 45).booster
        assertTrue(booster.running)
        assertEquals(3, booster.level)
        assertEquals(45, booster.minutes)
        assertEquals(listOf("v00092=3", "v00091=45", "v00094=1"), device.writes)

        device.writes.clear()
        assertFalse(client.stopBooster().booster.running)
        assertEquals(listOf("v00094=0"), device.writes)
    }

    @Test
    fun invalidBoosterIsNeverSent() {
        for ((level, minutes) in listOf(0 to 60, 5 to 60, 3 to 4, 3 to 181)) {
            assertThrows(IllegalArgumentException::class.java) { client.startBooster(level, minutes) }
        }
        assertEquals(emptyList<String>(), device.requests)
    }

    @Test
    fun unreachableDeviceIsReported() {
        device.close()
        assertThrows(HeliosException::class.java) { client.readAll() }
    }
}
