package com.tompi.helioscontrol.helios

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread

class HeliosClientTest {
    private val device = FakeHelios()
    private val client = HeliosClient("127.0.0.1", device.port, timeoutMs = 1_000, retryDelayMs = 5)

    private val status = DeviceStatus(
        fanPercent = 19, supplyRpm = 851, extractRpm = 867, preheaterPercent = 0,
        filterMinutes = 259_199, errorCode = 0, bypassOpen = false,
    )

    @After
    fun stop() = device.close()

    @Test
    fun everyCardReadsOnlyItsOwnVariables() {
        assertEquals(LevelState(level = 2, manual = false, quiet = false), client.readLevel())
        assertNames("v00102", "v00101", "v00099")

        assertEquals(Booster(running = false, remainingMinutes = 0, level = 4, minutes = 100), client.readBooster())
        assertNames("v00094", "v00093", "v00092", "v00091")

        assertEquals(
            Temperatures(outdoor = 5.3, supply = 18.9, extract = 21.4, exhaust = -1.5),
            client.readTemperatures(),
        )
        assertNames("v00104", "v00105", "v00107", "v00106")

        assertEquals(status, client.readStatus())
        assertNames("v00103", "v00348", "v00349", "v02117", "v01033", "v01123", "v02119")

        assertEquals(
            DeviceDetails(
                fanMinutes = 5_612_235, preheaterMinutes = 17_957,
                bypassRoomTemperature = 24, bypassOutdoorTemperature = 18,
                bypassFrom = MonthDay(6, 1), bypassTo = MonthDay(9, 30), firmware = "2.27",
            ),
            client.readDetails(),
        )
        assertNames("v01103", "v01105", "v01035", "v01036", "v02120", "v02121", "v02128", "v02129", "v01101")

        assertEquals(emptyList<String>(), device.writes)
    }

    private fun assertNames(vararg names: String) {
        assertEquals(names.toList(), device.names)
        device.names.clear()
    }

    /** A bájtok a valódi készülékhez leírt v00104-példával egyeznek (a tranzakciószám kivételével). */
    @Test
    fun framesMatchDocumentedExample() {
        client.readTemperatures()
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
    fun heatRecoveryNeedsRealTemperatureDifference() {
        assertEquals(87, Temperatures(outdoor = 7.6, supply = 19.3, extract = 21.1, exhaust = 10.2).recoveryPercent)
        assertNull(Temperatures(outdoor = 20.0, supply = 20.5, extract = 21.0, exhaust = 20.5).recoveryPercent)
        assertNull(Temperatures(outdoor = null, supply = 19.3, extract = 21.1, exhaust = 10.2).recoveryPercent)
    }

    @Test
    fun retriesTwiceAfterCollision() {
        device.collisions = 2
        assertEquals(2, client.readLevel().level)
    }

    @Test
    fun givesUpAfterThirdCollision() {
        device.collisions = 3
        assertThrows(HeliosBusyException::class.java) { client.readLevel() }
    }

    @Test
    fun rejectsValuesOutsideRange() {
        device.variables["v00102"] = "7"
        assertThrows(HeliosException::class.java) { client.readLevel() }
    }

    @Test
    fun unknownBypassDoesNotHideErrorCode() {
        device.variables.remove("v02119")
        device.variables["v01123"] = "4"
        assertEquals(status.copy(errorCode = 4, bypassOpen = null), client.readStatus())
    }

    @Test
    fun settingLevelSwitchesToManualFirst() {
        val state = client.setLevel(3)
        assertEquals(listOf("v00101=1", "v00102=3"), device.writes)
        assertTrue(state.manual)
        assertEquals(3, state.level)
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
        val booster = client.startBooster(level = 3, minutes = 45)
        assertTrue(booster.running)
        assertEquals(3, booster.level)
        assertEquals(45, booster.minutes)
        assertEquals(listOf("v00092=3", "v00091=45", "v00094=1"), device.writes)

        device.writes.clear()
        assertFalse(client.stopBooster().running)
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
    fun retriesConnectingUntilDeviceIsBack() {
        val port = device.port
        device.close()
        val patient = HeliosClient("127.0.0.1", port, retryDelayMs = 100)
        var restarted: FakeHelios? = null
        val restart = thread {
            Thread.sleep(200)
            restarted = FakeHelios(port)
        }
        try {
            assertEquals(3, patient.setLevel(3).level)
            assertEquals(listOf("v00101=1", "v00102=3"), restarted!!.writes)
        } finally {
            restart.join()
            restarted?.close()
        }
    }

    @Test
    fun startsOverOnceWhenConnectionIsLost() {
        device.drops = 1
        assertEquals(21.4, client.readTemperatures().extract!!, 0.0)

        device.drops = 2
        assertThrows(HeliosUnreachableException::class.java) { client.readTemperatures() }
    }

    @Test
    fun unreachableDeviceIsReported() {
        device.close()
        assertThrows(HeliosUnreachableException::class.java) { client.readLevel() }
    }
}
