package id.amazfit.navcompanion

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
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
    private var currentLocation: GeoPoint = GeoPoint(-6.200000, 106.816666) // Default Jakarta
    private var currentHeading: Double = 0.0
    private var currentSpeedKmh: Int = 0
    private var activeRoute: RouteResult? = null
    private var currentStepIndex: Int = 0

    private var routeLine: Polyline? = null
    private var userMarker: Marker? = null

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
                val q = etSearch.text.toString().trim()
                if (q.isNotEmpty()) searchAndRoute(q)
                true
            } else {
                false
            }
        }

        findViewById<Button>(R.id.btnSearch).setOnClickListener {
            val q = etSearch.text.toString().trim()
            if (q.isNotEmpty()) {
                searchAndRoute(q)
            }
        }

        findViewById<Button>(R.id.btnStop).setOnClickListener {
            activeRoute = null
            routeLine?.let { mapView.overlays.remove(it) }
            mapView.invalidate()
            pushPayload(active = false)
            tvStatus.text = "Navigasi dihentikan • Server siap"
        }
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

        // Long press on map to route directly to tapped point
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
        val granted = ActivityCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!granted) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                1001
            )
        } else {
            startGps()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGps() {
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 2f, this)
        locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let {
            onLocationChanged(it)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startGps()
        }
    }

    private fun searchAndRoute(query: String) {
        tvStatus.text = "Mencari \"$query\"..."
        thread {
            try {
                val found = OsmRouter.searchPlace(query)
                if (found == null) {
                    runOnUiThread { tvStatus.text = "Lokasi tidak ditemukan" }
                    return@thread
                }
                startRoutingTo(found.first, found.second)
            } catch (e: Exception) {
                runOnUiThread { tvStatus.text = "Gagal mencari: ${e.message}" }
            }
        }
    }

    private fun startRoutingTo(dest: GeoPoint, label: String) {
        runOnUiThread { tvStatus.text = "Menghitung rute ke $label..." }
        thread {
            try {
                val route = OsmRouter.fetchRoute(currentLocation, dest)
                if (route == null) {
                    runOnUiThread { tvStatus.text = "Rute tidak ditemukan" }
                    return@thread
                }
                activeRoute = route
                currentStepIndex = 0
                runOnUiThread {
                    routeLine?.let { mapView.overlays.remove(it) }
                    routeLine = Polyline().apply {
                        setPoints(route.geometry)
                        outlinePaint.color = Color.parseColor("#00E5FF")
                        outlinePaint.strokeWidth = 12f
                    }
                    mapView.overlays.add(routeLine)
                    mapView.invalidate()
                    Toast.makeText(this, "Rute ke $label siap", Toast.LENGTH_SHORT).show()
                }
                pushPayload(active = true)
            } catch (e: Exception) {
                runOnUiThread { tvStatus.text = "Error routing: ${e.message}" }
            }
        }
    }

    override fun onLocationChanged(location: Location) {
        currentLocation = GeoPoint(location.latitude, location.longitude)
        if (location.hasBearing()) {
            currentHeading = location.bearing.toDouble()
        }
        currentSpeedKmh = if (location.hasSpeed()) (location.speed * 3.6).toInt() else 0

        userMarker?.position = currentLocation
        mapView.controller.animateTo(currentLocation)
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

        // Advance step if user is within 25m of current step target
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

    override fun onDestroy() {
        super.onDestroy()
        navServer.stop()
        if (::locationManager.isInitialized) {
            locationManager.removeUpdates(this)
        }
    }
}
