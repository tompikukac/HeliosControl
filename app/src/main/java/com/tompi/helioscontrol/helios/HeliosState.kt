package com.tompi.helioscontrol.helios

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
)

data class DeviceStatus(
    val errorCode: Long,
    /** null, ha a készülék nem adta meg */
    val bypassOpen: Boolean?,
)
