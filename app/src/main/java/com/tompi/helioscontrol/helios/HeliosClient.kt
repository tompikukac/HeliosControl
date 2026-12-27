package com.tompi.helioscontrol.helios

import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/** A készülék nem érhető el, vagy nem értelmezhető választ adott. */
class HeliosException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Egy olvasható változó; [maxChars] az érték legnagyobb hossza a Helios leírása szerint. */
private enum class Variable(val id: String, val maxChars: Int) {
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
    BYPASS("v02119", 1),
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
    private val timeoutMs: Int = 4_000,
    private val retryDelayMs: Long = 250,
) {
    /** Mindent egyetlen kapcsolaton olvas. */
    fun readAll(): HeliosReading = session {
        // A hőmérséklet az első, mert az állapot végén a bypass olvasása megszakíthatja a kapcsolatot.
        val temperatures = readTemperatures()
        HeliosReading(readStatus(), temperatures)
    }

    fun readTemperatures(): Temperatures = session { readTemperatures() }

    fun readStatus(): HeliosStatus = session { readStatus() }

    /** Kézi módba vált, beállítja a fokozatot, és a visszaolvasott állapotot adja. */
    fun setLevel(level: Int): HeliosStatus {
        require(level in LEVELS) { "A fokozat csak 0 és 4 közötti lehet: $level" }
        return session {
            write(Variable.MODE, 1)
            write(Variable.LEVEL, level)
            readStatusUntil { it.manual && it.level == level }
        }
    }

    /** Beállítja a booster fokozatát és idejét, majd elindítja. */
    fun startBooster(level: Int, minutes: Int): HeliosStatus {
        require(level in BOOSTER_LEVELS) { "A booster fokozata csak 1 és 4 közötti lehet: $level" }
        require(minutes in BOOSTER_MINUTES) { "A booster ideje csak 5 és 180 perc közötti lehet: $minutes" }
        return session {
            write(Variable.BOOSTER_LEVEL, level)
            write(Variable.BOOSTER_MINUTES, minutes)
            write(Variable.BOOSTER, 1)
            readStatusUntil { it.booster.running && it.booster.level == level && it.booster.minutes == minutes }
        }
    }

    fun stopBooster(): HeliosStatus = session {
        write(Variable.BOOSTER, 0)
        readStatusUntil { !it.booster.running }
    }

    private fun <T> session(block: Session.() -> T): T =
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                socket.soTimeout = timeoutMs
                socket.tcpNoDelay = true
                Session(socket).block()
            }
        } catch (e: HeliosException) {
            throw e
        } catch (e: IOException) {
            throw HeliosException("A készülék nem elérhető ($host)", e)
        }

    private inner class Session(socket: Socket) {
        private val input = DataInputStream(socket.getInputStream().buffered())
        private val output = socket.getOutputStream()
        private var transaction = 0

        /** A készülék kis késéssel is átveheti az írást, ezért eltéréskor egyszer újraolvas. */
        fun readStatusUntil(accepted: (HeliosStatus) -> Boolean): HeliosStatus {
            val status = readStatus()
            if (accepted(status)) return status
            Thread.sleep(retryDelayMs)
            return readStatus()
        }

        fun readTemperatures() = Temperatures(
            outdoor = readTemperature(Variable.OUTDOOR),
            supply = readTemperature(Variable.SUPPLY),
            extract = readTemperature(Variable.EXTRACT),
            exhaust = readTemperature(Variable.EXHAUST),
        )

        fun readStatus() = HeliosStatus(
            manual = readFlag(Variable.MODE),
            level = readInt(Variable.LEVEL, LEVELS),
            booster = Booster(
                running = readFlag(Variable.BOOSTER),
                remainingMinutes = readInt(Variable.BOOSTER_REMAINING, 0..999),
                level = readInt(Variable.BOOSTER_LEVEL, LEVELS),
                minutes = readInt(Variable.BOOSTER_MINUTES, 0..999),
            ),
            quiet = readFlag(Variable.QUIET),
            errorCode = read(Variable.ERROR_CODE).let { it.toLongOrNull() ?: invalid(Variable.ERROR_CODE, it) },
            // A v02119 nincs benne a hivatalos leírásban: ha a készülék hibát ad rá, vagy nem válaszol,
            // a többi adat attól még jó. Ezért ez az utolsó olvasás a kapcsolaton.
            bypassOpen = try {
                readFlag(Variable.BYPASS)
            } catch (_: IOException) {
                null
            }
        )

        fun write(variable: Variable, value: Int) = sendText("${variable.id}=$value")

        private fun readFlag(variable: Variable) = readInt(variable, 0..1) == 1

        private fun readInt(variable: Variable, allowed: IntRange): Int {
            val text = read(variable)
            return text.toIntOrNull()?.takeIf { it in allowed } ?: invalid(variable, text)
        }

        private fun readTemperature(variable: Variable): Double? {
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
        private fun read(variable: Variable): String {
            repeat(1 + MAX_RETRIES) { attempt ->
                if (attempt > 0) Thread.sleep(retryDelayMs)
                sendText(variable.id)
                val answer = receiveText(variable)
                if (answer.startsWith("${variable.id}=")) return answer.substringAfter('=').trim()
            }
            throw HeliosException("A készülék foglalt, másik program is használja")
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
        private const val NO_SENSOR = 9999.0
    }
}
