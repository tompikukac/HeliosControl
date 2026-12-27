package com.tompi.helioscontrol.helios

/** A készülék működési állapota, hőmérsékletek nélkül. */
data class HeliosStatus(
    val manual: Boolean,
    val level: Int,
    val booster: Booster,
    val quiet: Boolean,
    val errorCode: Long,
    /** null, ha a készülék nem adta meg */
    val bypassOpen: Boolean?,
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
)

/** Egy olvasás eredménye; ami null, azt az a művelet nem olvasta. */
data class HeliosReading(
    val status: HeliosStatus? = null,
    val temperatures: Temperatures? = null,
)
