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

    private val navServer = NavLocalServer(8765)
    private var currentLocation: GeoPoint = GeoPoint(-6.200000, 106.816666)
    private var hasLocationFix: Boolean = false
    private var currentHeading: Double = 0.0
    private var currentSpeedKmh: Int = 0
    private var activeRoute: RouteResult? = null
    private var currentStepIndex: Int = 0

    private var routeLine: Polyline? = null
    private var userMarker: Marker? = null
    private var destMarker: Marker? = null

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
        navServer.start()
        requestLocationAndStart()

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
            requestLocationAndStart()
            mapView.controller.animateTo(currentLocation)
            mapView.controller.setZoom(17.0)
            if (!hasLocationFix) {
                Toast.makeText(this, "Menunggu sinyal GPS/Jaringan...", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<Button>(R.id.btnStop).setOnClickListener {
            activeRoute = null
            routeLine?.let { mapView.overlays.remove(it) }
            destMarker?.let { mapView.overlays.remove(it) }
            mapView.invalidate()
            pushPayload(active = false)
            tvStatus.text = "Navigasi dihentikan • Server siap"
        }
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
            5. Jam akan otomatis menampilkan panah belokan, jarak, mini-map, ETA, dan bergetar saat mendekati belokan.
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

    private fun requestLocationAndStart() {
        val fineGranted = ActivityCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ActivityCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted && !coarseGranted) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                1001
            )
        } else {
            startLocationUpdates()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager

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
            tvStatus.text = "Aktifkan GPS/Lokasi di pengaturan HP Anda"
            Toast.makeText(this, "GPS/Lokasi HP dalam keadaan mati", Toast.LENGTH_LONG).show()
        } else {
            tvStatus.text = "Mencari sinyal lokasi... (atau tekan lama peta)"
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001 && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
            startLocationUpdates()
        } else {
            tvStatus.text = "Izin lokasi ditolak"
        }
    }

    private fun searchAndRoute(query: String) {
        tvStatus.text = "Mencari \"$query\"..."
        Toast.makeText(this, "Mencari \"$query\"...", Toast.LENGTH_SHORT).show()
        thread {
            try {
                val bias = if (hasLocationFix) currentLocation else null
                val found = OsmRouter.searchPlace(query, bias)
                if (found == null) {
                    runOnUiThread {
                        tvStatus.text = "Lokasi \"$query\" tidak ditemukan"
                        Toast.makeText(this, "Lokasi tidak ditemukan", Toast.LENGTH_SHORT).show()
                    }
                    return@thread
                }
                startRoutingTo(found.first, found.second)
            } catch (e: Exception) {
                runOnUiThread {
                    tvStatus.text = "Gagal mencari: ${e.message}"
                    Toast.makeText(this, "Gagal mencari: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun startRoutingTo(dest: GeoPoint, label: String) {
        runOnUiThread { tvStatus.text = "Menghitung rute ke $label..." }
        thread {
            try {
                val route = OsmRouter.fetchRoute(currentLocation, dest)
                if (route == null) {
                    runOnUiThread {
                        tvStatus.text = "Rute tidak ditemukan"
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

                    if (route.geometry.size >= 2) {
                        val box = BoundingBox.fromGeoPoints(route.geometry)
                        mapView.zoomToBoundingBox(box, true, 120)
                    }
                    mapView.invalidate()
                    Toast.makeText(this, "Rute ke $label siap", Toast.LENGTH_SHORT).show()
                }
                pushPayload(active = true)
            } catch (e: Exception) {
                runOnUiThread {
                    tvStatus.text = "Error routing: ${e.message}"
                    Toast.makeText(this, "Error routing: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onLocationChanged(location: Location) {
        val firstFix = !hasLocationFix
        hasLocationFix = true
        currentLocation = GeoPoint(location.latitude, location.longitude)
        if (location.hasBearing()) {
            currentHeading = location.bearing.toDouble()
        }
        currentSpeedKmh = if (location.hasSpeed()) (location.speed * 3.6).toInt() else 0

        userMarker?.position = currentLocation
        if (firstFix || activeRoute != null) {
            mapView.controller.animateTo(currentLocation)
        }
        if (firstFix && activeRoute == null) {
            mapView.controller.setZoom(17.0)
            tvStatus.text = "Lokasi terdeteksi • Tekan lama peta atau cari tujuan"
        }
        mapView.invalidate()

        pushPayload(active = activeRoute != null)
    }

    private fun pushPayload(active: Boolean) {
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
                put("routePoints", JSONArray())
            }
            navServer.updatePayload(json.toString())
            return
        }

        if (currentStepIndex < route.steps.size - 1) {
            val nextTarget = route.steps[currentStepIndex + 1].location
            if (currentLocation.distanceToAsDouble(nextTarget) < 25.0) {
                currentStepIndex++
            }
        }

        val currentStep = route.steps[currentStepIndex]
        val nextStep = route.steps.getOrNull(currentStepIndex + 1) ?: currentStep
        val distToTurn = currentLocation.distanceToAsDouble(nextStep.location)

        var remainingDist = distToTurn
        var remainingTime = 0.0
        for (i in (currentStepIndex + 1) until route.steps.size) {
            remainingDist += route.steps[i].distanceMeters
            remainingTime += route.steps[i].durationSeconds
        }

        val maneuver = OsmRouter.mapManeuver(nextStep.maneuverType, nextStep.modifier)
        val miniMapPoints = OsmRouter.projectNearbyRoutePoints(
            userPos = currentLocation,
            headingDeg = currentHeading,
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
            put("heading", currentHeading)
            put("routePoints", miniMapPoints)
        }
        navServer.updatePayload(json.toString())

        runOnUiThread {
            tvStatus.text = "${nextStep.streetName.ifBlank { maneuver }} • ${distToTurn.toInt()} m"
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
        navServer.stop()
        if (::locationManager.isInitialized) {
            locationManager.removeUpdates(this)
        }
    }
}
