package com.tompi.helioscontrol.helios

import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/**
 * A művelet nem sikerült, például mert a készülék nem értelmezhető választ adott.
 * Az üzenetek a naplóba valók: a felületen megjelenő, lefordított szöveget a kivétel fajtája dönti el.
 */
open class HeliosException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Ismételten másik program változója jött vissza. */
class HeliosBusyException(message: String) : HeliosException(message)

/** Nincs kapcsolat a készülékkel, vagy nem válaszol. */
class HeliosUnreachableException(message: String, cause: Throwable) : HeliosException(message, cause)

/** A már felépült kapcsolat szakadt meg. */
private class ConnectionLostException(cause: IOException) : IOException(cause)

/** Egy változó; [maxChars] az érték legnagyobb hossza a Helios leírása szerint. */
private enum class Variable(val id: String, val maxChars: Int) {
    DEVICE_NAME("v00000", 31),
    MODE("v00101", 1),
    LEVEL("v00102", 1),
    OUTDOOR("v00104", 7),
    SUPPLY("v00105", 7),
    EXHAUST("v00106", 7),
    EXTRACT("v00107", 7),
    BOOSTER("v00094", 1),
    BOOSTER_LEVEL("v00092", 1),
    BOOSTER_MINUTES("v00091", 3),
    BOOSTER_REMAINING("v00093", 3),
    QUIET("v00099", 1),
    ERROR_CODE("v01123", 10),
    WARNING_CODE("v01124", 3),
    BYPASS("v02119", 1),
    SUPPLY_RPM("v00348", 4),
    EXTRACT_RPM("v00349", 4),
    PREHEATER_PERCENT("v02117", 3),
    FILTER_MINUTES("v01033", 10),
    FILTER_MONTHS("v01032", 2),
    FILTER_RESET("v01034", 1),
    ERROR_RESET("v01120", 1),
    FAN_MINUTES("v01103", 10),
    PREHEATER_MINUTES("v01105", 10),
    BYPASS_ROOM("v01035", 2),
    BYPASS_OUTDOOR("v01036", 2),
    BYPASS_FROM_DAY("v02120", 2),
    BYPASS_FROM_MONTH("v02121", 2),
    BYPASS_TO_DAY("v02128", 2),
    BYPASS_TO_MONTH("v02129", 2),
    FIRMWARE("v01101", 5),
}

/**
 * Helios easyControls 2.x kliens. A Modbus TCP fölött a változók ASCII szövegként mennek.
 *
 * Minden művelet külön kapcsolatot nyit, és a végén bontja. A hívások blokkolnak.
 * Szándékosan nincs Android-függősége, hogy a későbbi Windows-változat is használhassa.
 */
class HeliosClient(
    private val host: String,
    private val port: Int = DEFAULT_PORT,
    private val timeoutMs: Int = 2_000,
    private val connectTimeoutMs: Int = 1_500,
    private val retryDelayMs: Long = 250,
) {
    fun readLevel(): LevelState = session { readLevel() }

    fun readBooster(): Booster = session { readBooster() }

    fun readTemperatures(): Temperatures = session {
        Temperatures(
            outdoor = readTemperature(Variable.OUTDOOR),
            supply = readTemperature(Variable.SUPPLY),
            extract = readTemperature(Variable.EXTRACT),
            exhaust = readTemperature(Variable.EXHAUST),
        )
    }

    fun readFilter(): Filter = session { readFilter() }

    /** Szűrőcsere után újraindítja a csere időzítőjét. */
    fun restartFilterTimer(): Filter = session {
        write(Variable.FILTER_RESET, 1)
        readUntil({ it.justRestarted }, attempts = 4) { readFilter() }
    }

    fun readErrors(): DeviceErrors = session { readErrors() }

    /** Törli a hibajelzéseket; ha egy hiba oka megmaradt, a készülék újra jelezheti. */
    fun clearErrors(): DeviceErrors = session {
        write(Variable.ERROR_RESET, 1)
        readUntil({ it.errorCode == 0L }, attempts = 4) { readErrors() }
    }

    fun readBypass(): Bypass = session {
        Bypass(
            // A v02119 nincs benne a hivatalos leírásban: ha a készülék nem ismeri, a többi adat attól még jó.
            open = try {
                readFlag(Variable.BYPASS)
            } catch (_: HeliosException) {
                null
            },
            roomTemperature = readInt(Variable.BYPASS_ROOM, 0..99),
            outdoorTemperature = readInt(Variable.BYPASS_OUTDOOR, 0..99),
            from = MonthDay(
                day = readInt(Variable.BYPASS_FROM_DAY, 1..31),
                month = readInt(Variable.BYPASS_FROM_MONTH, 1..12),
            ),
            to = MonthDay(
                day = readInt(Variable.BYPASS_TO_DAY, 1..31),
                month = readInt(Variable.BYPASS_TO_MONTH, 1..12),
            ),
        )
    }

    fun readStatus(): DeviceStatus = session {
        DeviceStatus(
            supplyRpm = readInt(Variable.SUPPLY_RPM, 0..9999),
            extractRpm = readInt(Variable.EXTRACT_RPM, 0..9999),
            preheaterPercent = readInt(Variable.PREHEATER_PERCENT, 0..100),
            fanMinutes = readLong(Variable.FAN_MINUTES),
            preheaterMinutes = readLong(Variable.PREHEATER_MINUTES),
            sdCardWorn = read(Variable.DEVICE_NAME).contains("SD-Card", ignoreCase = true),
            firmware = read(Variable.FIRMWARE),
        )
    }

    /** Kézi módba vált, beállítja a fokozatot, és a visszaolvasott állapotot adja. */
    fun setLevel(level: Int): LevelState {
        require(level in LEVELS) { "A fokozat csak 0 és 4 közötti lehet: $level" }
        return session {
            write(Variable.MODE, 1)
            write(Variable.LEVEL, level)
            readUntil({ it.manual && it.level == level }) { readLevel() }
        }
    }

    /** Beállítja a booster fokozatát és idejét, majd elindítja. */
    fun startBooster(level: Int, minutes: Int): Booster {
        require(level in BOOSTER_LEVELS) { "A booster fokozata csak 1 és 4 közötti lehet: $level" }
        require(minutes in BOOSTER_MINUTES) { "A booster ideje csak 5 és 180 perc közötti lehet: $minutes" }
        return session {
            write(Variable.BOOSTER_LEVEL, level)
            write(Variable.BOOSTER_MINUTES, minutes)
            write(Variable.BOOSTER, 1)
            readUntil({ it.running && it.level == level && it.minutes == minutes }) { readBooster() }
        }
    }

    fun stopBooster(): Booster = session {
        write(Variable.BOOSTER, 0)
        readUntil({ !it.running }) { readBooster() }
    }

    /**
     * Ha a kapcsolat menet közben szakad meg, egyszer elölről kezdi az egészet. Írásnál is
     * megismételhető, mert minden parancs konkrét értéket állít be.
     */
    private fun <T> session(block: Session.() -> T): T =
        try {
            try {
                runSession(block)
            } catch (e: ConnectionLostException) {
                Thread.sleep(retryDelayMs)
                runSession(block)
            }
        } catch (e: HeliosException) {
            throw e
        } catch (e: IOException) {
            throw HeliosUnreachableException("A készülék nem elérhető ($host)", e)
        }

    private fun <T> runSession(block: Session.() -> T): T =
        connect().use { socket ->
            try {
                socket.soTimeout = timeoutMs
                socket.tcpNoDelay = true
                Session(socket).block()
            } catch (e: HeliosException) {
                throw e
            } catch (e: IOException) {
                throw ConnectionLostException(e)
            }
        }

    /**
     * A wifi ébredésekor az első kapcsolódás elveszhet, ezért egyre hosszabb szünetekkel újrapróbálja.
     * Ilyenkor még semmi nem ment el a készüléknek, így az írásoknál is biztonságos.
     */
    private fun connect(): Socket {
        var pause = retryDelayMs
        repeat(CONNECT_ATTEMPTS - 1) {
            try {
                return openSocket()
            } catch (_: IOException) {
                Thread.sleep(pause)
                pause *= 2
            }
        }
        return openSocket()
    }

    private fun openSocket(): Socket {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
            return socket
        } catch (e: IOException) {
            socket.close()
            throw e
        }
    }

    private inner class Session(socket: Socket) {
        private val input = DataInputStream(socket.getInputStream().buffered())
        private val output = socket.getOutputStream()
        private var transaction = 0

        /** A készülék kis késéssel is átveheti az írást, ezért eltéréskor újraolvas, összesen [attempts] alkalommal. */
        fun <T> readUntil(accepted: (T) -> Boolean, attempts: Int = 2, read: () -> T): T {
            repeat(attempts - 1) {
                val value = read()
                if (accepted(value)) return value
                Thread.sleep(retryDelayMs)
            }
            return read()
        }

        fun readFilter() = Filter(
            minutesLeft = readLong(Variable.FILTER_MINUTES),
            intervalMonths = readInt(Variable.FILTER_MONTHS, 1..12),
        )

        fun readErrors() = DeviceErrors(
            errorCode = readLong(Variable.ERROR_CODE),
            warningCode = readLong(Variable.WARNING_CODE),
        )

        fun readLevel() = LevelState(
            level = readInt(Variable.LEVEL, LEVELS),
            manual = readFlag(Variable.MODE),
            quiet = readFlag(Variable.QUIET),
        )

        fun readBooster() = Booster(
            running = readFlag(Variable.BOOSTER),
            remainingMinutes = readInt(Variable.BOOSTER_REMAINING, 0..999),
            level = readInt(Variable.BOOSTER_LEVEL, LEVELS),
            minutes = readInt(Variable.BOOSTER_MINUTES, 0..999),
        )

        fun write(variable: Variable, value: Int) = sendText("${variable.id}=$value")

        fun readFlag(variable: Variable) = readInt(variable, 0..1) == 1

        fun readLong(variable: Variable): Long {
            val text = read(variable)
            return text.toLongOrNull() ?: invalid(variable, text)
        }

        fun readInt(variable: Variable, allowed: IntRange): Int {
            val text = read(variable)
            return text.toIntOrNull()?.takeIf { it in allowed } ?: invalid(variable, text)
        }

        fun readTemperature(variable: Variable): Double? {
            val text = read(variable)
            val value = text.toDoubleOrNull()?.takeIf { it.isFinite() } ?: invalid(variable, text)
            return value.takeIf { it < NO_SENSOR }
        }

        private fun invalid(variable: Variable, text: String): Nothing =
            throw HeliosException("Érvénytelen érték a készüléktől: ${variable.id}=$text")

        /**
         * A készülékben egyetlen közös puffer van. Ha a név elküldése és az olvasás közé másik
         * kliens ékelődik, az ő változója jön vissza, ezért a nevet mindig ellenőrizni kell.
         */
        fun read(variable: Variable): String {
            repeat(1 + MAX_RETRIES) { attempt ->
                if (attempt > 0) Thread.sleep(retryDelayMs)
                sendText(variable.id)
                val answer = receiveText(variable)
                if (answer.startsWith("${variable.id}=")) return answer.substringAfter('=').trim()
            }
            throw HeliosBusyException("A készülék foglalt, másik program is használja")
        }

        private fun sendText(text: String) {
            var data = text.toByteArray(Charsets.US_ASCII) + 0
            if (data.size % 2 != 0) data += 0
            val registers = data.size / 2
            val header = byteArrayOf(WRITE_REGISTERS, 0, START_ADDRESS, 0, registers.toByte(), data.size.toByte())
            exchange(header + data)
        }

        private fun receiveText(variable: Variable): String {
            // név + '=' + érték + lezáró nulla, két bájt regiszterenként, felfelé kerekítve
            val registers = (variable.id.length + 1 + variable.maxChars + 1 + 1) / 2
            val answer = exchange(byteArrayOf(READ_REGISTERS, 0, START_ADDRESS, 0, registers.toByte()))
            val length = answer.getOrNull(1)?.toInt()?.and(0xFF)
            if (length != answer.size - 2) throw HeliosException("Hibás hosszúságú válasz a készüléktől")
            return String(answer, 2, length, Charsets.US_ASCII).substringBefore('\u0000')
        }

        /** Elküld egy kérést, és a válasz törzsét adja vissza a függvénykóddal kezdve. */
        private fun exchange(pdu: ByteArray): ByteArray {
            transaction++
            val length = pdu.size + 1
            output.write(
                byteArrayOf(
                    (transaction shr 8).toByte(), transaction.toByte(),
                    0, 0,
                    (length shr 8).toByte(), length.toByte(),
                    UNIT_ID,
                ) + pdu
            )
            output.flush()

            val answeredTransaction = input.readUnsignedShort()
            val protocol = input.readUnsignedShort()
            val answerLength = input.readUnsignedShort()
            if (protocol != 0 || answerLength !in 3..254) throw HeliosException("Ez nem Modbus-válasz")
            input.readByte() // unit ID
            val answer = ByteArray(answerLength - 1).also(input::readFully)
            if (answeredTransaction != transaction) throw HeliosException("Nem a kéréshez tartozó válasz érkezett")
            if (answer[0] != pdu[0]) throw HeliosException("A készülék elutasította a kérést (Modbus-hiba: ${answer[1]})")
            return answer
        }
    }

    companion object {
        const val DEFAULT_PORT = 502
        val LEVELS = 0..4
        val BOOSTER_LEVELS = 1..4
        val BOOSTER_MINUTES = 5..180

        private const val UNIT_ID = 180.toByte()
        private const val START_ADDRESS: Byte = 1
        private const val READ_REGISTERS: Byte = 3
        private const val WRITE_REGISTERS: Byte = 16
        private const val MAX_RETRIES = 2
        private const val CONNECT_ATTEMPTS = 4
        private const val NO_SENSOR = 9999.0
    }
}
