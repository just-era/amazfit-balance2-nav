package id.amazfit.navcompanion

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity(), LocationListener {

    private lateinit var mapView: MapView
    private lateinit var etSearch: EditText
    private lateinit var tvStatus: TextView
    private lateinit var locationManager: LocationManager

    @Volatile private var currentLocation: GeoPoint = GeoPoint(-6.200000, 106.816666)
    @Volatile private var hasLocationFix: Boolean = false
    @Volatile private var hasValidBearing: Boolean = false
    @Volatile private var currentHeading: Double = 0.0
    @Volatile private var currentSpeedKmh: Int = 0
    @Volatile private var activeRoute: RouteResult? = null
    @Volatile private var activeDestination: GeoPoint? = null
    @Volatile private var activeDestLabel: String = ""
    @Volatile private var currentStepIndex: Int = 0
    @Volatile private var lastRerouteMs: Long = 0L
    @Volatile private var lastMapRenderMs: Long = 0L
    @Volatile private var lastMapPos: GeoPoint? = null
    @Volatile private var lastMapHeading: Double = -999.0
    @Volatile private var isRenderingMap: Boolean = false

    private var routeLine: Polyline? = null
    private var userMarker: Marker? = null
    private var destMarker: Marker? = null
    private var lastNavSummary: String = "Mencari sinyal lokasi..."

    private val uiHandler = Handler(Looper.getMainLooper())
    private val watchStatusTicker = object : Runnable {
        override fun run() {
            updateStatusBar()
            uiHandler.postDelayed(this, 2000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        setContentView(R.layout.activity_main)

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val rootLayout = findViewById<View>(R.id.rootLayout)
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        mapView = findViewById(R.id.mapView)
        etSearch = findViewById(R.id.etSearch)
        tvStatus = findViewById(R.id.tvStatus)

        setupMap()
        NavLocalServer.start()
        requestPermissionsAndStart()

        etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                triggerSearch()
                true
            } else {
                false
            }
        }

        findViewById<Button>(R.id.btnSearch).setOnClickListener {
            triggerSearch()
        }

        findViewById<Button>(R.id.btnGuide).setOnClickListener {
            showGuideDialog()
        }

        findViewById<Button>(R.id.btnMyLocation).setOnClickListener {
            requestPermissionsAndStart()
            mapView.controller.animateTo(currentLocation)
            mapView.controller.setZoom(17.0)
            if (!hasLocationFix) {
                Toast.makeText(this, "Menunggu sinyal GPS/Jaringan...", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<Button>(R.id.btnStop).setOnClickListener {
            activeRoute = null
            activeDestination = null
            activeDestLabel = ""
            routeLine?.let { mapView.overlays.remove(it) }
            destMarker?.let { mapView.overlays.remove(it) }
            mapView.invalidate()
            pushPayload(active = false)
            NavForegroundService.stop(this)
            NavLocalServer.start()
            lastNavSummary = "Navigasi dihentikan"
            updateStatusBar()
        }

        uiHandler.post(watchStatusTicker)
    }

    private fun updateStatusBar() {
        val watchBadge = if (NavLocalServer.isWatchConnected()) "Jam: Terhubung ✓" else "Jam: Menunggu"
        tvStatus.text = "$watchBadge • $lastNavSummary"
    }

    private fun triggerSearch() {
        hideKeyboard()
        val q = etSearch.text.toString().trim()
        if (q.isEmpty()) {
            Toast.makeText(this, "Ketik nama tujuan terlebih dahulu", Toast.LENGTH_SHORT).show()
            return
        }
        searchAndRoute(q)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        currentFocus?.let { imm.hideSoftInputFromWindow(it.windowToken, 0) }
    }

    private fun showGuideDialog() {
        val message = """
            1. Aktifkan GPS / Lokasi dan Bluetooth di HP Anda.
            2. Pastikan aplikasi Zepp terhubung ke Amazfit Balance 2 dan berjalan di latar belakang (matikan pembatasan baterai untuk Zepp).
            3. Ketik tujuan di kolom atas lalu tekan "Rute" (atau tekan lama titik di peta).
            4. Buka aplikasi "Amazfit Nav" di jam Amazfit Balance 2 Anda.
            5. Status bawah di HP akan berubah menjadi "Jam: Terhubung ✓" saat jam berhasil membaca data.
            6. Tekan "Stop" di HP untuk mengakhiri navigasi.
        """.trimIndent()

        AlertDialog.Builder(this)
            .setTitle("Cara Penggunaan Amazfit Nav")
            .setMessage(message)
            .setPositiveButton("Mengerti", null)
            .show()
    }

    private fun setupMap() {
        mapView.setTileSource(TileSourceFactory.MAPNIK)
        mapView.setMultiTouchControls(true)
        mapView.controller.setZoom(16.0)
        mapView.controller.setCenter(currentLocation)

        userMarker = Marker(mapView).apply {
            position = currentLocation
            title = "Posisi Anda"
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        }
        mapView.overlays.add(userMarker)

        val eventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean = false
            override fun longPressHelper(p: GeoPoint?): Boolean {
                p?.let { startRoutingTo(it, "Titik Peta") }
                return true
            }
        })
        mapView.overlays.add(eventsOverlay)
    }

    private fun requestPermissionsAndStart() {
        val needed = mutableListOf<String>()
        val fineGranted = ActivityCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ActivityCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted && !coarseGranted) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifGranted = ActivityCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!notifGranted) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 1001)
        }

        if (fineGranted || coarseGranted) {
            startLocationUpdates()
            startNavServiceSafely("Menunggu rute...")
        }
    }

    private fun startNavServiceSafely(text: String) {
        try {
            NavForegroundService.start(this, text)
        } catch (_: Exception) {
            NavLocalServer.start()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        // Remove previous listeners first to avoid duplicates
        try {
            locationManager.removeUpdates(this)
        } catch (_: Exception) {
        }

        val providers = mutableListOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            providers.add(0, LocationManager.FUSED_PROVIDER)
        }

        var bestLast: Location? = null
        var anyEnabled = false

        for (provider in providers) {
            try {
                if (locationManager.isProviderEnabled(provider)) {
                    anyEnabled = true
                    locationManager.requestLocationUpdates(provider, 1000L, 2f, this)
                }
                val last = locationManager.getLastKnownLocation(provider)
                if (last != null && (bestLast == null || last.time > bestLast.time)) {
                    bestLast = last
                }
            } catch (_: Exception) {
            }
        }

        if (bestLast != null) {
            onLocationChanged(bestLast)
        } else if (!anyEnabled) {
            lastNavSummary = "Aktifkan GPS HP"
            updateStatusBar()
            Toast.makeText(this, "GPS/Lokasi HP dalam keadaan mati", Toast.LENGTH_LONG).show()
        } else {
            lastNavSummary = "Mencari sinyal lokasi..."
            updateStatusBar()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001) {
            val locGranted = ActivityCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED || ActivityCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (locGranted) {
                startLocationUpdates()
                startNavServiceSafely("Menunggu rute...")
            } else {
                lastNavSummary = "Izin lokasi ditolak"
                updateStatusBar()
            }
        }
    }

    private fun searchAndRoute(query: String) {
        lastNavSummary = "Mencari \"$query\"..."
        updateStatusBar()
        Toast.makeText(this, "Mencari \"$query\"...", Toast.LENGTH_SHORT).show()
        thread {
            try {
                val bias = if (hasLocationFix) currentLocation else null
                val found = OsmRouter.searchPlace(query, bias)
                if (found == null) {
                    runOnUiThread {
                        lastNavSummary = "Lokasi tidak ditemukan"
                        updateStatusBar()
                        Toast.makeText(this, "Lokasi \"$query\" tidak ditemukan", Toast.LENGTH_SHORT).show()
                    }
                    return@thread
                }
                startRoutingTo(found.first, found.second)
            } catch (e: Exception) {
                runOnUiThread {
                    lastNavSummary = "Gagal cari: ${e.message}"
                    updateStatusBar()
                    Toast.makeText(this, "Gagal mencari: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun startRoutingTo(dest: GeoPoint, label: String, isReroute: Boolean = false) {
        activeDestination = dest
        activeDestLabel = label
        runOnUiThread {
            lastNavSummary = if (isReroute) "Menghitung ulang rute..." else "Menghitung rute ke $label..."
            updateStatusBar()
        }
        thread {
            try {
                val route = OsmRouter.fetchRoute(currentLocation, dest)
                if (route == null) {
                    runOnUiThread {
                        lastNavSummary = "Rute tidak ditemukan"
                        updateStatusBar()
                        Toast.makeText(this, "Rute tidak ditemukan", Toast.LENGTH_SHORT).show()
                    }
                    return@thread
                }
                activeRoute = route
                currentStepIndex = 0
                runOnUiThread {
                    routeLine?.let { mapView.overlays.remove(it) }
                    destMarker?.let { mapView.overlays.remove(it) }

                    routeLine = Polyline().apply {
                        setPoints(route.geometry)
                        outlinePaint.color = Color.parseColor("#00E5FF")
                        outlinePaint.strokeWidth = 12f
                    }
                    destMarker = Marker(mapView).apply {
                        position = dest
                        title = label
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    }
                    mapView.overlays.add(routeLine)
                    mapView.overlays.add(destMarker)

                    if (!isReroute && route.geometry.size >= 2) {
                        val box = BoundingBox.fromGeoPoints(route.geometry)
                        mapView.zoomToBoundingBox(box, true, 120)
                    }
                    mapView.invalidate()
                    if (!isReroute) {
                        Toast.makeText(this, "Rute ke $label siap", Toast.LENGTH_SHORT).show()
                    }
                    startNavServiceSafely("Navigasi ke $label")
                }
                pushPayload(active = true, forceMapRender = true)
            } catch (e: Exception) {
                runOnUiThread {
                    lastNavSummary = "Error routing: ${e.message}"
                    updateStatusBar()
                    if (!isReroute) {
                        Toast.makeText(this, "Error routing: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    override fun onLocationChanged(location: Location) {
        val firstFix = !hasLocationFix
        hasLocationFix = true
        currentLocation = GeoPoint(location.latitude, location.longitude)
        val speedMs = if (location.hasSpeed()) location.speed else 0f
        currentSpeedKmh = (speedMs * 3.6).toInt()
        if (location.hasBearing() && speedMs >= 1.5f) {
            currentHeading = location.bearing.toDouble()
            hasValidBearing = true
        }

        userMarker?.position = currentLocation
        if (firstFix || activeRoute != null) {
            mapView.controller.animateTo(currentLocation)
        }
        if (firstFix && activeRoute == null) {
            mapView.controller.setZoom(17.0)
            lastNavSummary = "GPS OK • Tekan lama peta / cari tujuan"
            updateStatusBar()
        }
        mapView.invalidate()

        pushPayload(active = activeRoute != null, forceMapRender = firstFix)
    }

    private fun pushPayload(active: Boolean, forceMapRender: Boolean = false) {
        val route = activeRoute
        if (!active || route == null || route.steps.isEmpty()) {
            val json = JSONObject().apply {
                put("active", false)
                put("maneuver", "straight")
                put("distanceToTurn", 0)
                put("totalDistance", 0)
                put("etaSeconds", 0)
                put("speedKmh", currentSpeedKmh)
                put("streetName", "")
                put("nextStreet", "")
                put("heading", currentHeading)
                put("mapSeq", NavLocalServer.getMapSeq())
                put("routePoints", JSONArray())
            }
            NavLocalServer.updatePayload(json.toString())
            if (forceMapRender || NavLocalServer.getMapSeq() == 0) {
                maybeRenderMapImage(currentLocation, currentHeading, null, force = true)
            }
            return
        }

        // Check off-route distance (> 65m away from route polyline -> auto reroute every 10s)
        val (closestIdx, distToRoute) = OsmRouter.findClosestPoint(currentLocation, route.geometry)
        val dest = activeDestination
        val now = System.currentTimeMillis()
        if (distToRoute > 65.0 && dest != null && (now - lastRerouteMs) > 10000L) {
            lastRerouteMs = now
            startRoutingTo(dest, activeDestLabel.ifBlank { "Tujuan" }, isReroute = true)
            return
        }

        // Advance step robustly (even if user skipped past an intermediate step)
        for (idx in (route.steps.size - 1) downTo (currentStepIndex + 1)) {
            if (currentLocation.distanceToAsDouble(route.steps[idx].location) < 35.0) {
                currentStepIndex = idx
                break
            }
        }

        val currentStep = route.steps[currentStepIndex]
        val nextStep = route.steps.getOrNull(currentStepIndex + 1) ?: currentStep
        val distToTurn = currentLocation.distanceToAsDouble(nextStep.location)

        // Include proportional remaining time of current step so ETA is never 0
        val currentStepRatio = if (currentStep.distanceMeters > 1.0) {
            (distToTurn / currentStep.distanceMeters).coerceIn(0.0, 1.0)
        } else 0.0
        var remainingDist = distToTurn
        var remainingTime = currentStep.durationSeconds * currentStepRatio
        for (i in (currentStepIndex + 1) until route.steps.size) {
            remainingDist += route.steps[i].distanceMeters
            remainingTime += route.steps[i].durationSeconds
        }

        // If stationary (no GPS bearing yet), align mini-map with upcoming route direction
        var effectiveHeading = currentHeading
        if (!hasValidBearing && route.geometry.size >= 2) {
            val nextVertexIdx = (closestIdx + 1).coerceAtMost(route.geometry.lastIndex)
            if (nextVertexIdx > closestIdx) {
                effectiveHeading = OsmRouter.bearingDegrees(
                    route.geometry[closestIdx],
                    route.geometry[nextVertexIdx]
                )
            }
        }

        val maneuver = OsmRouter.mapManeuver(nextStep.maneuverType, nextStep.modifier)
        val miniMapPoints = OsmRouter.projectNearbyRoutePoints(
            userPos = currentLocation,
            headingDeg = effectiveHeading,
            route = route.geometry
        )

        val json = JSONObject().apply {
            put("active", true)
            put("maneuver", maneuver)
            put("distanceToTurn", distToTurn.toInt())
            put("totalDistance", remainingDist.toInt())
            put("etaSeconds", remainingTime.toInt())
            put("speedKmh", currentSpeedKmh)
            put("streetName", currentStep.streetName)
            put("nextStreet", nextStep.streetName.ifBlank { "Ikuti rute" })
            put("heading", effectiveHeading)
            put("mapSeq", NavLocalServer.getMapSeq())
            put("routePoints", miniMapPoints)
        }
        NavLocalServer.updatePayload(json.toString())

        maybeRenderMapImage(currentLocation, effectiveHeading, route.geometry, forceMapRender)

        runOnUiThread {
            lastNavSummary = "${nextStep.streetName.ifBlank { maneuver }} • ${distToTurn.toInt()} m"
            updateStatusBar()
        }
    }

    private fun maybeRenderMapImage(
        userPos: GeoPoint,
        headingDeg: Double,
        routeGeom: List<GeoPoint>?,
        force: Boolean
    ) {
        if (isRenderingMap) return
        val now = System.currentTimeMillis()
        val prevPos = lastMapPos
        val moved = prevPos == null || userPos.distanceToAsDouble(prevPos) >= 15.0
        val rawDiff = kotlin.math.abs(headingDeg - lastMapHeading) % 360.0
        val headingDiff = if (rawDiff > 180.0) 360.0 - rawDiff else rawDiff
        val rotated = lastMapHeading < -100.0 || headingDiff >= 20.0
        val elapsed = now - lastMapRenderMs

        if (!force && (!moved && !rotated || elapsed < 3000L)) {
            return
        }

        isRenderingMap = true
        lastMapRenderMs = now
        lastMapPos = GeoPoint(userPos.latitude, userPos.longitude)
        lastMapHeading = headingDeg

        thread(isDaemon = true, name = "NavMapRender") {
            try {
                val png = NavMapRenderer.renderMapPng(userPos, headingDeg, routeGeom)
                if (png != null && png.isNotEmpty()) {
                    NavLocalServer.updateMapPng(png)
                    // Refresh JSON payload with updated mapSeq without re-triggering render
                    pushPayload(active = activeRoute != null, forceMapRender = false)
                }
            } finally {
                isRenderingMap = false
            }
        }
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacks(watchStatusTicker)
        if (::locationManager.isInitialized) {
            locationManager.removeUpdates(this)
        }
        if (activeRoute == null) {
            NavForegroundService.stop(this)
            NavLocalServer.stop()
        }
    }
}
