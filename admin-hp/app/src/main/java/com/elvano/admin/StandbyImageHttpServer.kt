package com.elvano.admin

import java.io.Closeable
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.UUID
import kotlin.concurrent.thread

/** One-shot, token-protected HTTP transfer endpoint for a single compressed standby image. */
class StandbyImageHttpServer(private val payload: ByteArray) : Closeable {
    private val token = UUID.randomUUID().toString().replace("-", "")
    private val server = ServerSocket(0)
    @Volatile private var closed = false
    val url: String

    init {
        require(payload.isNotEmpty() && payload.size <= 1_000_000) { "Standby image must be <= 1 MB" }
        val ip = privateLanAddress() ?: throw IllegalStateException("HP tidak memiliki alamat IPv4 LAN privat")
        url = "http://$ip:${server.localPort}/$token"
        server.soTimeout = 60_000
        thread(name = "ElvanoStandbyHttp", isDaemon = true) {
            try {
                server.use { socket ->
                    val client = socket.accept()
                    client.soTimeout = 8_000
                    client.getInputStream().bufferedReader(Charsets.US_ASCII).use { reader ->
                        val request = reader.readLine().orEmpty()
                        while (reader.readLine()?.isNotEmpty() == true) Unit
                        val valid = request.startsWith("GET /$token HTTP/")
                        val output = client.getOutputStream()
                        if (valid) {
                            output.write(("HTTP/1.1 200 OK\r\nContent-Type: image/webp\r\nContent-Length: ${payload.size}\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n").toByteArray(Charsets.US_ASCII))
                            output.write(payload)
                        } else {
                            output.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                        }
                        output.flush()
                    }
                    client.close()
                }
            } catch (_: Exception) {
                close()
            } finally { closed = true }
        }
    }

    override fun close() {
        if (!closed) {
            closed = true
            try { server.close() } catch (_: Exception) { }
        }
    }

    private fun privateLanAddress(): String? {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
        while (interfaces.hasMoreElements()) {
            val network = interfaces.nextElement()
            if (!network.isUp || network.isLoopback) continue
            val addresses = network.inetAddresses
            while (addresses.hasMoreElements()) {
                val address = addresses.nextElement() as? Inet4Address ?: continue
                val host = address.hostAddress ?: continue
                val p = host.split(".").mapNotNull { it.toIntOrNull() }
                if (p.size == 4 && (p[0] == 10 || (p[0] == 172 && p[1] in 16..31) || (p[0] == 192 && p[1] == 168))) return host
            }
        }
        return null
    }
}
