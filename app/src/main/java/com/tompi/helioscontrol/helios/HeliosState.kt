package com.tompi.helioscontrol.helios

import kotlin.math.abs
import kotlin.math.roundToInt

data class LevelState(
    val level: Int,
    val manual: Boolean,
    val quiet: Boolean,
)

/** A booster (a Helios leírásában party mód): adott ideig adott fokozaton megy, aztán magától leáll. */
data class Booster(
    val running: Boolean,
    val remainingMinutes: Int,
    /** A készülékben tárolt beállítás, akkor is érvényes, ha a booster nem fut. */
    val level: Int,
    val minutes: Int,
)

/** A négy hőmérséklet °C-ban; null, ha nincs érzékelő. */
data class Temperatures(
    val outdoor: Double?,
    val supply: Double?,
    val extract: Double?,
    val exhaust: Double?,
) {
    /**
     * A hővisszanyerés hatásfoka százalékban: a külső levegő mennyit vett fel a lakás hőjéből.
     * null, ha hiányzik érzékelő, vagy túl kicsi a hőkülönbség ahhoz, hogy a számnak értelme legyen.
     */
    val recoveryPercent: Int?
        get() {
            if (outdoor == null || supply == null || extract == null) return null
            val difference = extract - outdoor
            if (abs(difference) < MIN_DIFFERENCE) return null
            return ((supply - outdoor) / difference * 100).roundToInt().coerceIn(0, 100)
        }

    private companion object {
        const val MIN_DIFFERENCE = 5.0
    }
}

data class DeviceStatus(
    val fanPercent: Int,
    val supplyRpm: Int,
    val extractRpm: Int,
    val preheaterPercent: Int,
    /** A készülék időzítője, nem a szűrő szennyezettsége; 0, ha a csere esedékes. */
    val filterMinutes: Long,
    val errorCode: Long,
    /** null, ha a készülék nem adta meg */
    val bypassOpen: Boolean?,
)

data class MonthDay(val month: Int, val day: Int)

/** Ritkán változó adatok a készülékről. */
data class DeviceDetails(
    val fanMinutes: Long,
    val preheaterMinutes: Long,
    /** A bypass e fölötti benti és kinti hőmérsékletnél, a két dátum között nyithat. */
    val bypassRoomTemperature: Int,
    val bypassOutdoorTemperature: Int,
    val bypassFrom: MonthDay,
    val bypassTo: MonthDay,
    val firmware: String,
)
