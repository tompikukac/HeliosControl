package com.tompi.helioscontrol

import com.tompi.helioscontrol.helios.HeliosClient

/** A beállított cím: IP-cím vagy gépnév, elhagyható porttal. */
data class Address(val host: String, val port: Int = HeliosClient.DEFAULT_PORT) {
    override fun toString() = if (port == HeliosClient.DEFAULT_PORT) host else "$host:$port"

    companion object {
        val DEFAULT = Address("192.168.1.123")

        private val hostName = Regex("[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?")
        private val numeric = Regex("[0-9.]+")

        /** null, ha a szöveg nem érvényes cím */
        fun parse(text: String): Address? {
            val parts = text.trim().split(':')
            if (parts.size > 2 || !hostName.matches(parts[0])) return null
            if (numeric.matches(parts[0])) {
                val octets = parts[0].split('.')
                if (octets.size != 4 || octets.any { it.length > 3 || it.toIntOrNull() !in 0..255 }) return null
            }
            val port = if (parts.size == 1) HeliosClient.DEFAULT_PORT else parts[1].toIntOrNull() ?: return null
            return if (port in 1..65535) Address(parts[0], port) else null
        }
    }
}
