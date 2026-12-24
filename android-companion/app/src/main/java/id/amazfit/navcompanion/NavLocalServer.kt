package id.amazfit.navcompanion

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

object NavLocalServer {

    private const val PORT = 8765
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val lastRequestMs = AtomicLong(0L)
    private val currentJson = AtomicReference(
        """{"active":false,"maneuver":"straight","distanceToTurn":0,"totalDistance":0,"etaSeconds":0,"speedKmh":0,"streetName":"","nextStreet":"","heading":0,"routePoints":[]}"""
    )

    fun updatePayload(json: String) {
        currentJson.set(json)
    }

    fun isWatchConnected(): Boolean {
        val last = lastRequestMs.get()
        return last > 0L && (System.currentTimeMillis() - last) <= 6000L
    }

    fun isRunning(): Boolean = running.get()

    fun start() {
        if (running.getAndSet(true)) return
        thread(isDaemon = true, name = "NavLocalServer") {
            try {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress("127.0.0.1", PORT), 16)
                }
                serverSocket = ss

                while (running.get()) {
                    val client = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    thread(isDaemon = true) {
                        client.use { socket ->
                            try {
                                socket.soTimeout = 3000
                                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                                // Drain full HTTP request headers until blank line to prevent TCP RST
                                var line = reader.readLine()
                                while (line != null && line.isNotEmpty()) {
                                    line = reader.readLine()
                                }

                                lastRequestMs.set(System.currentTimeMillis())
                                val body = currentJson.get().toByteArray(Charsets.UTF_8)
                                val out: OutputStream = socket.getOutputStream()
                                val header = buildString {
                                    append("HTTP/1.1 200 OK\r\n")
                                    append("Content-Type: application/json; charset=utf-8\r\n")
                                    append("Access-Control-Allow-Origin: *\r\n")
                                    append("Cache-Control: no-store\r\n")
                                    append("Content-Length: ${body.size}\r\n")
                                    append("Connection: close\r\n\r\n")
                                }.toByteArray(Charsets.UTF_8)
                                out.write(header)
                                out.write(body)
                                out.flush()
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                running.set(false)
            }
        }
    }

    fun stop() {
        running.set(false)
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
    }
}
