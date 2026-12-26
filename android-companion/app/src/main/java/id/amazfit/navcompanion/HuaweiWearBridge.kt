package id.amazfit.navcompanion

import android.content.Context
import com.huawei.wearengine.HiWear
import com.huawei.wearengine.auth.AuthCallback
import com.huawei.wearengine.auth.Permission
import com.huawei.wearengine.common.WearEngineErrorCode
import com.huawei.wearengine.device.Device
import com.huawei.wearengine.p2p.Message
import com.huawei.wearengine.p2p.P2pClient
import com.huawei.wearengine.p2p.Receiver
import com.huawei.wearengine.p2p.SendCallback
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Crash-safe bridge to Huawei Wear Engine SDK (v5.0.3.303).
 * Supports ALL Huawei smartwatches:
 * - Lite Wearable (HarmonyOS LiteOS): Watch Fit 5 / Fit 5 Pro / Fit 4 / Fit 3, Watch GT 3 / GT 4 / GT 5 / GT 6, Ultimate, D2
 * - Smart Wearable (HarmonyOS / HarmonyOS NEXT): Watch 3 / Watch 4 / Watch 5 / Watch 6
 *
 * Safely no-ops on phones without Huawei Health / HMS Core so Amazfit users are completely unaffected.
 */
object HuaweiWearBridge {

    @Volatile private var connectedDevice: Device? = null
    @Volatile private var connectedName: String = ""
    @Volatile private var lastStatusMessage: String = "Belum terhubung"
    @Volatile private var activeP2pClient: P2pClient? = null
    @Volatile private var receiver: Receiver? = null
    @Volatile private var mapSlot: Int = 0

    private val lastJsonSentMs = AtomicLong(0L)
    private val isSendingFile = AtomicBoolean(false)
    private val fileSendStartedMs = AtomicLong(0L)

    @Volatile var onZoomRequested: ((Int) -> Unit)? = null
    @Volatile var onToggleCompassRequested: (() -> Unit)? = null

    fun isConnected(): Boolean = connectedDevice != null

    fun getDeviceName(): String = connectedName

    fun getLastStatus(): String = lastStatusMessage

    /**
     * Checks availability, requests Wear Engine DEVICE_MANAGER authorization,
     * discovers the connected Huawei watch, and registers the P2P zoom command receiver.
     */
    fun connectAndAuthorize(context: Context, onResult: ((Boolean, String) -> Unit)? = null) {
        if (!SavedPlacesManager.isHuaweiEnabled(context)) {
            connectedDevice = null
            connectedName = ""
            lastStatusMessage = "Nonaktif"
            onResult?.invoke(false, "Mode Huawei Watch belum diaktifkan")
            return
        }

        val appCtx = context.applicationContext
        try {
            val deviceClient = HiWear.getDeviceClient(appCtx)
            deviceClient.hasAvailableDevices()
                .addOnSuccessListener { hasDevices ->
                    if (!hasDevices) {
                        connectedDevice = null
                        connectedName = ""
                        lastStatusMessage = "Tidak ada jam Huawei terhubung di Huawei Health"
                        onResult?.invoke(false, lastStatusMessage)
                        return@addOnSuccessListener
                    }
                    ensurePermissionAndBind(appCtx, onResult)
                }
                .addOnFailureListener { e ->
                    connectedDevice = null
                    connectedName = ""
                    lastStatusMessage = "Huawei Health / Wear Engine belum siap (${e.message ?: "error"})"
                    onResult?.invoke(false, lastStatusMessage)
                }
        } catch (t: Throwable) {
            connectedDevice = null
            connectedName = ""
            lastStatusMessage = "Huawei Wear Engine tidak tersedia (${t.message ?: "HMS"})"
            onResult?.invoke(false, lastStatusMessage)
        }
    }

    private fun ensurePermissionAndBind(context: Context, onResult: ((Boolean, String) -> Unit)?) {
        try {
            val authClient = HiWear.getAuthClient(context)
            val perms = arrayOf(Permission.DEVICE_MANAGER)
            authClient.checkPermissions(perms)
                .addOnSuccessListener { granted ->
                    if (granted != null && granted.all { it }) {
                        bindConnectedDevice(context, onResult)
                    } else {
                        authClient.requestPermission(object : AuthCallback {
                            override fun onOk(permissions: Array<out Permission>?) {
                                bindConnectedDevice(context, onResult)
                            }

                            override fun onCancel() {
                                lastStatusMessage = "Izin Wear Engine ditolak di Huawei Health"
                                onResult?.invoke(false, lastStatusMessage)
                            }
                        }, Permission.DEVICE_MANAGER)
                    }
                }
                .addOnFailureListener { e ->
                    lastStatusMessage = "Gagal cek izin Wear Engine (${e.message ?: "error"})"
                    onResult?.invoke(false, lastStatusMessage)
                }
        } catch (t: Throwable) {
            lastStatusMessage = "Auth Wear Engine error (${t.message ?: "HMS"})"
            onResult?.invoke(false, lastStatusMessage)
        }
    }

    private fun bindConnectedDevice(context: Context, onResult: ((Boolean, String) -> Unit)?) {
        try {
            HiWear.getDeviceClient(context).bondedDevices
                .addOnSuccessListener { devices ->
                    val dev = devices?.firstOrNull { it.isConnected }
                    if (dev == null) {
                        connectedDevice = null
                        connectedName = ""
                        lastStatusMessage = "Jam Huawei terpasang tapi tidak terkoneksi Bluetooth"
                        onResult?.invoke(false, lastStatusMessage)
                        return@addOnSuccessListener
                    }

                    connectedDevice = dev
                    connectedName = dev.name ?: "Huawei Watch"
                    val client = buildP2pClient(context)
                    activeP2pClient = client
                    registerIncomingReceiver(client, dev)

                    // Ping watch app to verify installation
                    client.ping(dev) { code ->
                        if (code == WearEngineErrorCode.ERROR_CODE_P2P_WATCH_APP_RUNNING ||
                            code == WearEngineErrorCode.ERROR_CODE_P2P_WATCH_APP_NOT_RUNNING
                        ) {
                            lastStatusMessage = "Terhubung: $connectedName ✓"
                            onResult?.invoke(true, lastStatusMessage)
                        } else {
                            lastStatusMessage = "Jam $connectedName terhubung (app jam belum terpasang / kode $code)"
                            onResult?.invoke(true, lastStatusMessage)
                        }
                    }
                }
                .addOnFailureListener { e ->
                    connectedDevice = null
                    connectedName = ""
                    lastStatusMessage = "Gagal baca perangkat Huawei (${e.message ?: "error"})"
                    onResult?.invoke(false, lastStatusMessage)
                }
        } catch (t: Throwable) {
            connectedDevice = null
            connectedName = ""
            lastStatusMessage = "Gagal hubungkan Huawei Watch (${t.message ?: "error"})"
            onResult?.invoke(false, lastStatusMessage)
        }
    }

    private fun buildP2pClient(context: Context): P2pClient {
        val pkg = SavedPlacesManager.getHuaweiWatchPkg(context)
        val fp = SavedPlacesManager.getHuaweiWatchFingerprint(context)
        return HiWear.getP2pClient(context).apply {
            setPeerPkgName(pkg)
            if (fp.isNotBlank()) {
                setPeerFingerPrint(fp)
            }
        }
    }

    private fun registerIncomingReceiver(client: P2pClient, device: Device) {
        try {
            receiver?.let { old ->
                try { client.unregisterReceiver(old) } catch (_: Throwable) {}
            }
            val newReceiver = Receiver { message ->
                try {
                    if (message != null && message.type == Message.MESSAGE_TYPE_DATA && message.data != null) {
                        val text = String(message.data, Charsets.UTF_8)
                        val obj = JSONObject(text)
                        if (obj.optString("cmd") == "zoom") {
                            val z = obj.optInt("zoom", -1)
                            if (z in 14..18) {
                                onZoomRequested?.invoke(z)
                            }
                        } else if (obj.optString("cmd") == "toggleCompass") {
                            onToggleCompassRequested?.invoke()
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            receiver = newReceiver
            client.registerReceiver(device, newReceiver)
        } catch (_: Throwable) {
        }
    }

    /**
     * Pushes compact JSON telemetry (< 1 KB limit of Wear Engine P2P message) to the Huawei watch.
     */
    fun sendNavTelemetry(context: Context, fullJson: JSONObject) {
        if (!SavedPlacesManager.isHuaweiEnabled(context)) return
        val dev = connectedDevice ?: return
        val client = activeP2pClient ?: return

        val now = System.currentTimeMillis()
        if (now - lastJsonSentMs.get() < 900L) return
        lastJsonSentMs.set(now)

        try {
            // Keep telemetry compact (< 950 bytes limit of Wear Engine P2P) without routePoints array
            val compact = JSONObject().apply {
                put("active", fullJson.optBoolean("active", false))
                put("maneuver", fullJson.optString("maneuver", "straight"))
                put("distanceToTurn", fullJson.optInt("distanceToTurn", 0))
                put("turnProgress", fullJson.optInt("turnProgress", 0))
                put("totalDistance", fullJson.optInt("totalDistance", 0))
                put("etaSeconds", fullJson.optInt("etaSeconds", 0))
                put("speedKmh", fullJson.optInt("speedKmh", 0))
                put("paceText", fullJson.optString("paceText", "--:--"))
                put("speedLimit", fullJson.optInt("speedLimit", 0))
                put("overspeed", fullJson.optBoolean("overspeed", false))
                put("streetName", fullJson.optString("streetName", "").take(36))
                put("nextStreet", fullJson.optString("nextStreet", "").take(36))
                put("vehicle", fullJson.optString("vehicle", "Motor"))
                put("arrivalTime", fullJson.optString("arrivalTime", ""))
                put("zoom", fullJson.optInt("zoom", 16))
                put("heading", fullJson.optDouble("heading", 0.0).toInt())
                put("northUp", fullJson.optBoolean("northUp", false))
                put("trailMode", fullJson.optBoolean("trailMode", false))
                put("headingBack", fullJson.optBoolean("headingBack", false))
                put("offRoute", fullJson.optBoolean("offRoute", false))
                put("offRouteDist", fullJson.optInt("offRouteDist", 0))
                put("autoScreenOff", fullJson.optBoolean("autoScreenOff", true))
                put("wakeAlert", fullJson.optBoolean("wakeAlert", false))
                put("nextWpName", fullJson.optString("nextWpName", "").take(18))
                put("nextWpDist", fullJson.optInt("nextWpDist", 0))
                put("nextWpClimb", fullJson.optInt("nextWpClimb", 0))
                put("climbAhead", fullJson.optInt("climbAhead", 0))
                put("descentAhead", fullJson.optInt("descentAhead", 0))
                put("hasElevation", fullJson.optBoolean("hasElevation", false))
                fullJson.optJSONArray("elevBins")?.let { put("elevBins", it) }
                put("mapSeq", fullJson.optInt("mapSeq", 0))
            }
            val bytes = compact.toString().toByteArray(Charsets.UTF_8)
            if (bytes.size > 1000) {
                // Fallback if elevBins pushed over 1KB: drop elevBins so telemetry still arrives
                compact.remove("elevBins")
            }
            val finalBytes = compact.toString().toByteArray(Charsets.UTF_8)
            if (finalBytes.size > 1000) return

            val msg = Message.Builder().setPayload(finalBytes).build()
            client.send(dev, msg, object : SendCallback {
                override fun onSendResult(resultCode: Int) {
                    if (resultCode == WearEngineErrorCode.ERROR_CODE_DEVICE_IS_NOT_CONNECTED) {
                        connectedDevice = null
                        connectedName = ""
                    }
                }

                override fun onSendProgress(progress: Long) {}
            })
        } catch (_: Throwable) {
        }
    }

    /**
     * Pushes the rendered AMOLED map PNG file to the Huawei watch via Wear Engine P2P File Transfer.
     * Uses alternating filenames (huawei_map_0.png / huawei_map_1.png) so the watch Image widget always refreshes.
     */
    fun sendMapPng(context: Context, pngBytes: ByteArray) {
        if (!SavedPlacesManager.isHuaweiEnabled(context)) return
        val dev = connectedDevice ?: return
        val client = activeP2pClient ?: return

        val now = System.currentTimeMillis()
        if (isSendingFile.get() && (now - fileSendStartedMs.get()) < 10000L) {
            return
        }
        isSendingFile.set(true)
        fileSendStartedMs.set(now)

        try {
            mapSlot = (mapSlot + 1) % 2
            val outFile = File(context.cacheDir, "huawei_map_$mapSlot.png")
            outFile.writeBytes(pngBytes)

            val msg = Message.Builder().setPayload(outFile).build()
            client.send(dev, msg, object : SendCallback {
                override fun onSendResult(resultCode: Int) {
                    isSendingFile.set(false)
                }

                override fun onSendProgress(progress: Long) {}
            })
        } catch (_: Throwable) {
            isSendingFile.set(false)
        }
    }

    fun release() {
        try {
            val client = activeP2pClient
            val rec = receiver
            if (client != null && rec != null) {
                client.unregisterReceiver(rec)
            }
        } catch (_: Throwable) {
        }
        receiver = null
        activeP2pClient = null
        connectedDevice = null
        connectedName = ""
    }
}
