package id.amazfit.navcompanion

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class NavLocalServer(private val port: Int = 8765) {

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val currentJson = AtomicReference(
        """{"active":false,"maneuver":"straight","distanceToTurn":0,"totalDistance":0,"etaSeconds":0,"speedKmh":0,"streetName":"","nextStreet":"","heading":0,"routePoints":[]}"""
    )

    fun updatePayload(json: String) {
        currentJson.set(json)
    }

    fun start() {
        if (running.getAndSet(true)) return
        thread(isDaemon = true, name = "NavLocalServer") {
            try {
                serverSocket = ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"))
                while (running.get()) {
                    val client = serverSocket?.accept() ?: break
                    thread(isDaemon = true) {
                        client.use { socket ->
                            try {
                                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                                reader.readLine() // Read request line
                                val body = currentJson.get().toByteArray(Charsets.UTF_8)
                                val out: OutputStream = socket.getOutputStream()
                                val header = buildString {
                                    append("HTTP/1.1 200 OK\r\n")
                                    append("Content-Type: application/json; charset=utf-8\r\n")
                                    append("Access-Control-Allow-Origin: *\r\n")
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
