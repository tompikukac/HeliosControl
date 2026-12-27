package com.tompi.helioscontrol.helios

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** Szimulált készülék: egyetlen közös pufferrel, mint az igazi. */
class FakeHelios(port: Int = 0) : AutoCloseable {
    val variables = mutableMapOf(
        "v00101" to "0", "v00102" to "2", "v00104" to "5.3", "v00105" to "18.9",
        "v00106" to "-1.5", "v00107" to "21.4", "v00094" to "0", "v00093" to "0",
        "v00091" to "100", "v00092" to "4",
        "v00348" to "851", "v00349" to "867", "v02117" to "0", "v01033" to "259199",
        "v01103" to "5612235", "v01105" to "17957", "v01035" to "24", "v01036" to "18",
        "v02120" to "1", "v02121" to "6", "v02128" to "30", "v02129" to "9", "v01101" to "2.27",
        "v00000" to "KWL", "v01124" to "0", "v01032" to "6",
        "v00099" to "0", "v01123" to "0", "v02119" to "0",
    )
    val requests = mutableListOf<String>()
    val writes = mutableListOf<String>()

    /** A lekérdezett változók nevei, sorrendben. */
    val names = mutableListOf<String>()

    /** Ennyi olvasásnál válaszol egy másik kliens változójával. */
    var collisions = 0
    var ignoreWrites = false

    /** Ennyi kapcsolatot bont az ötödik kérésnél. */
    var drops = 0

    private var buffer = ""
    private val server = ServerSocket(port, 5, InetAddress.getLoopbackAddress())
    val port get() = server.localPort

    init {
        thread(isDaemon = true) {
            try {
                while (true) server.accept().use(::serve)
            } catch (_: IOException) {
                // leállították
            }
        }
    }

    private fun serve(socket: Socket) {
        val input = DataInputStream(socket.getInputStream())
        var handled = 0
        try {
            while (true) {
                val header = ByteArray(6).also(input::readFully)
                val body = ByteArray(header[5].toInt()).also(input::readFully)
                if (drops > 0 && ++handled == 5) {
                    drops--
                    return
                }
                requests += (header + body).joinToString(" ") { "%02X".format(it) }
                val answer = byteArrayOf(body[0]) + handle(body.drop(1).toByteArray())
                socket.getOutputStream().write(header.copyOf(5) + answer.size.toByte() + answer)
            }
        } catch (_: EOFException) {
            // a kliens bontott
        }
    }

    private fun handle(pdu: ByteArray): ByteArray {
        if (pdu[0].toInt() == 16) {
            buffer = String(pdu, 6, pdu.size - 6, Charsets.US_ASCII).trimEnd('\u0000')
            if ('=' in buffer) {
                writes += buffer
                if (!ignoreWrites) {
                    variables[buffer.substringBefore('=')] = buffer.substringAfter('=')
                    if (buffer == "v01034=1") variables["v01033"] = "259199"
                    if (buffer == "v01120=1") variables["v01123"] = "0"
                }
            } else {
                names += buffer
            }
            return pdu.copyOf(5)
        }
        val name = if (collisions > 0) "v00000".also { collisions-- } else buffer
        val value = variables[name] ?: return byteArrayOf(0x83.toByte(), 2)
        val size = pdu[4] * 2
        return byteArrayOf(3, size.toByte()) + "$name=$value".toByteArray().copyOf(size)
    }

    override fun close() = server.close()
}
