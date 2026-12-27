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

/** A szűrőcsere időzítője, nem a szűrő szennyezettsége; 0, ha a csere esedékes. */
data class Filter(val minutesLeft: Long, val intervalMonths: Int) {
    val due: Boolean get() = minutesLeft <= 0

    /** Az időzítő az elmúlt egy órában indult újra. A készülék 30 napos hónapokkal számol. */
    val justRestarted: Boolean get() = minutesLeft > intervalMonths * 30L * 24 * 60 - 60
}

data class MonthDay(val month: Int, val day: Int)

data class Bypass(
    /** null, ha a készülék nem adta meg */
    val open: Boolean?,
    /** E fölötti benti és kinti hőmérsékletnél, a két dátum között nyithat. */
    val roomTemperature: Int,
    val outdoorTemperature: Int,
    val from: MonthDay,
    val to: MonthDay,
)

data class DeviceStatus(
    val supplyRpm: Int,
    val extractRpm: Int,
    val preheaterPercent: Int,
    val fanMinutes: Long,
    val preheaterMinutes: Long,
    /** A készülék a típusneve helyén kéri az SD-kártya cseréjét. */
    val sdCardWorn: Boolean,
    val firmware: String,
)

/** Bitenként egy hiba, illetve figyelmeztetés; 0, ha nincs. */
data class DeviceErrors(val errorCode: Long, val warningCode: Long) {
    /** A hibák sorszáma a Helios táblázata szerint, 1-től 32-ig. */
    val errors: List<Int> get() = numbers(errorCode, 32)

    /** A figyelmeztetések sorszáma, 1-től 8-ig. */
    val warnings: List<Int> get() = numbers(warningCode, 8)

    private fun numbers(code: Long, count: Int) = (1..count).filter { code shr (it - 1) and 1L == 1L }
}
