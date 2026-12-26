package id.amazfit.navcompanion

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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
    @Volatile var onCompassLockRequested: ((Boolean?) -> Unit)? = null

    private val currentJson = AtomicReference(
        """{"active":false,"maneuver":"straight","distanceToTurn":0,"turnProgress":0,"totalDistance":0,"etaSeconds":0,"speedKmh":0,"paceText":"--:--","speedLimit":0,"overspeed":false,"streetName":"","nextStreet":"","vehicle":"Motor","arrivalTime":"","zoom":16,"heading":0,"northUp":false,"trailMode":false,"headingBack":false,"offRoute":false,"offRouteDist":0,"autoScreenOff":true,"wakeAlert":false,"nextWpName":"","nextWpDist":0,"nextWpClimb":0,"climbAhead":0,"descentAhead":0,"hasElevation":false,"elevBins":[],"mapSeq":0,"routePoints":[]}"""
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
        val boundLatch = CountDownLatch(1)
        thread(isDaemon = true, name = "NavLocalServer") {
            try {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress("127.0.0.1", PORT), 64)
                }
                serverSocket = ss
                boundLatch.countDown()

                while (running.get()) {
                    val client = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    thread(isDaemon = true) {
                        client.use { socket ->
                            try {
                                socket.soTimeout = 10000
                                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                                val requestLine = reader.readLine() ?: return@use
                                val path = requestLine.split(" ").getOrNull(1) ?: "/nav"

                                var line = reader.readLine()
                                while (line != null && line.isNotEmpty()) {
                                    line = reader.readLine()
                                }

                                val out: OutputStream = socket.getOutputStream()

                                when {
                                    // Shared offline-capable tile endpoint for phone osmdroid map
                                    path.startsWith("/tile/") -> {
                                        val clean = path.removePrefix("/tile/").substringBefore("?").removeSuffix(".png")
                                        val parts = clean.split("/")
                                        val z = parts.getOrNull(0)?.toIntOrNull()
                                        val x = parts.getOrNull(1)?.toIntOrNull()
                                        val y = parts.getOrNull(2)?.toIntOrNull()
                                        val png = if (z != null && x != null && y != null) {
                                            NavMapRenderer.getOrFetchTileBytes(z, x, y, allowNetwork = true)
                                        } else null
                                        writeBinaryResponse(out, png, "image/png", cacheControl = "public, max-age=604800")
                                    }

                                    // Rendered watch map PNG endpoint
                                    path.startsWith("/map.png") -> {
                                        lastRequestMs.set(System.currentTimeMillis())
                                        writeBinaryResponse(out, currentMapPng.get(), "image/png")
                                    }

                                    // Watch telemetry JSON endpoint
                                    else -> {
                                        lastRequestMs.set(System.currentTimeMillis())
                                        if (path.contains("zoom=")) {
                                            val zStr = path.substringAfter("zoom=").substringBefore("&")
                                            zStr.toIntOrNull()?.let { z ->
                                                if (z in 14..18) onZoomRequested?.invoke(z)
                                            }
                                        }
                                        if (path.contains("northUp=")) {
                                            val nStr = path.substringAfter("northUp=").substringBefore("&")
                                            if (nStr == "1" || nStr == "true") {
                                                onCompassLockRequested?.invoke(true)
                                            } else if (nStr == "0" || nStr == "false") {
                                                onCompassLockRequested?.invoke(false)
                                            }
                                        }
                                        val body = currentJson.get().toByteArray(Charsets.UTF_8)
                                        writeBinaryResponse(out, body, "application/json; charset=utf-8")
                                    }
                                }
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                running.set(false)
                boundLatch.countDown()
            }
        }
        try {
            boundLatch.await(600L, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
        }
    }

    private fun writeBinaryResponse(
        out: OutputStream,
        bytes: ByteArray?,
        contentType: String,
        cacheControl: String = "no-store"
    ) {
        if (bytes == null) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.UTF_8))
            out.flush()
            return
        }
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $contentType\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Cache-Control: $cacheControl\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        out.write(header)
        out.write(bytes)
        out.flush()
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
