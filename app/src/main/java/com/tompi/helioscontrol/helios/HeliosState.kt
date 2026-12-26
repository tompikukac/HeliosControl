package com.tompi.helioscontrol.helios

/** A készülék egy olvasáskor kapott állapota. A hőmérséklet null, ha nincs érzékelő. */
data class HeliosState(
    val manual: Boolean,
    val level: Int,
    val outdoor: Double?,
    val supply: Double?,
    val extract: Double?,
    val exhaust: Double?,
    val party: Boolean,
    val partyRemainingMinutes: Int,
    val quiet: Boolean,
    val errorCode: Long,
    /** null, ha a készülék nem adta meg */
    val bypassOpen: Boolean?,
)
