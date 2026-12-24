package id.amazfit.navcompanion

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

object NavLocalServer {

    private const val PORT = 8765
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val lastRequestMs = AtomicLong(0L)
    private val mapSeq = AtomicInteger(0)
    private val currentMapPng = AtomicReference<ByteArray?>(null)
    @Volatile var onZoomRequested: ((Int) -> Unit)? = null

    private val currentJson = AtomicReference(
        """{"active":false,"maneuver":"straight","distanceToTurn":0,"totalDistance":0,"etaSeconds":0,"speedKmh":0,"streetName":"","nextStreet":"","vehicle":"Mobil","arrivalTime":"","zoom":16,"heading":0,"mapSeq":0,"routePoints":[]}"""
    )

    fun updatePayload(json: String) {
        currentJson.set(json)
    }

    fun updateMapPng(pngBytes: ByteArray): Int {
        currentMapPng.set(pngBytes)
        return mapSeq.incrementAndGet()
    }

    fun getMapSeq(): Int = mapSeq.get()

    fun isWatchConnected(): Boolean {
        val last = lastRequestMs.get()
        return last > 0L && (System.currentTimeMillis() - last) <= 6000L
    }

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
                                socket.soTimeout = 4000
                                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                                val requestLine = reader.readLine() ?: return@use
                                val path = requestLine.split(" ").getOrNull(1) ?: "/nav"

                                var line = reader.readLine()
                                while (line != null && line.isNotEmpty()) {
                                    line = reader.readLine()
                                }

                                lastRequestMs.set(System.currentTimeMillis())

                                // Check optional watch zoom request: /nav?zoom=17
                                if (path.contains("zoom=")) {
                                    val zStr = path.substringAfter("zoom=").substringBefore("&")
                                    zStr.toIntOrNull()?.let { z ->
                                        if (z in 14..18) {
                                            onZoomRequested?.invoke(z)
                                        }
                                    }
                                }

                                val out: OutputStream = socket.getOutputStream()
                                if (path.startsWith("/map.png")) {
                                    val png = currentMapPng.get()
                                    if (png != null) {
                                        val header = buildString {
                                            append("HTTP/1.1 200 OK\r\n")
                                            append("Content-Type: image/png\r\n")
                                            append("Access-Control-Allow-Origin: *\r\n")
                                            append("Cache-Control: no-store\r\n")
                                            append("Content-Length: ${png.size}\r\n")
                                            append("Connection: close\r\n\r\n")
                                        }.toByteArray(Charsets.UTF_8)
                                        out.write(header)
                                        out.write(png)
                                    } else {
                                        val header = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                                            .toByteArray(Charsets.UTF_8)
                                        out.write(header)
                                    }
                                    out.flush()
                                } else {
                                    val body = currentJson.get().toByteArray(Charsets.UTF_8)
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
                                }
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
