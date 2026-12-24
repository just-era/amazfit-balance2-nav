package id.amazfit.navcompanion

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs

class MainActivity : AppCompatActivity(), LocationListener, TextToSpeech.OnInitListener {

    private lateinit var mapView: MapView
    private lateinit var etSearch: EditText
    private lateinit var btnClearSearch: TextView
    private lateinit var lvSuggestions: ListView
    private lateinit var searchCard: View
    private lateinit var navTopBanner: View
    private lateinit var tvNavArrow: TextView
    private lateinit var tvNavDistance: TextView
    private lateinit var tvNavInstruction: TextView
    private lateinit var btnVoiceToggle: TextView
    private lateinit var btnMapTheme: TextView
    private lateinit var idleBottomBar: View
    private lateinit var tvIdleStatus: TextView
    private lateinit var routePreviewSheet: View
    private lateinit var tvPreviewTitle: TextView
    private lateinit var tvPreviewSummary: TextView
    private lateinit var tvPreviewNote: TextView
    private lateinit var cbAvoidTolls: CheckBox
    private lateinit var altRoutesContainer: LinearLayout
    private lateinit var chipCar: TextView
    private lateinit var chipMotor: TextView
    private lateinit var chipWalk: TextView
    private lateinit var chipBus: TextView
    private lateinit var activeNavBottomBar: View
    private lateinit var tvActiveEta: TextView
    private lateinit var tvActiveMeta: TextView

    private lateinit var locationManager: LocationManager
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    @Volatile private var voiceEnabled = true
    private var lastSpokenKey = ""

    @Volatile private var currentLocation: GeoPoint = GeoPoint(-6.200000, 106.816666)
    @Volatile private var hasLocationFix: Boolean = false
    @Volatile private var hasValidBearing: Boolean = false
    @Volatile private var currentHeading: Double = 0.0
    @Volatile private var currentSpeedKmh: Int = 0

    @Volatile private var selectedMode: VehicleMode = VehicleMode.MOTORCYCLE
    @Volatile private var avoidTolls: Boolean = true
    @Volatile private var darkMapMode: Boolean = true
    @Volatile private var watchZoom: Int = 16

    // Preview vs Active Navigation state
    @Volatile private var previewDest: GeoPoint? = null
    @Volatile private var previewLabel: String = ""
    @Volatile private var previewRoutes: List<RouteResult> = emptyList()
    @Volatile private var selectedRouteIdx: Int = 0

    @Volatile private var isNavigating: Boolean = false
    @Volatile private var activeRoute: RouteResult? = null
    @Volatile private var activeDestination: GeoPoint? = null
    @Volatile private var activeDestLabel: String = ""
    @Volatile private var currentStepIndex: Int = 0
    @Volatile private var lastRerouteMs: Long = 0L

    @Volatile private var lastMapRenderMs: Long = 0L
    @Volatile private var lastMapPos: GeoPoint? = null
    @Volatile private var lastMapHeading: Double = -999.0
    @Volatile private var lastMapZoom: Int = -1
    @Volatile private var lastMapDark: Boolean = true
    @Volatile private var isRenderingMap: Boolean = false

    private val routeLines = mutableListOf<Polyline>()
    private var userMarker: Marker? = null
    private var destMarker: Marker? = null

    private val suggestions = mutableListOf<PlaceSuggestion>()
    private lateinit var suggestionAdapter: SuggestionAdapter
    private var searchRequestSeq = 0
    private var pendingSearchRunnable: Runnable? = null

    private val uiHandler = Handler(Looper.getMainLooper())
    private val statusTicker = object : Runnable {
        override fun run() {
            refreshStatusLabels()
            uiHandler.postDelayed(this, 2000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = "$packageName/2.0"
        setContentView(R.layout.activity_main)

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val topOverlay = findViewById<View>(R.id.topOverlay)
        val bottomOverlay = findViewById<View>(R.id.bottomOverlay)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootLayout)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            topOverlay.setPadding(dp(12), bars.top + dp(8), dp(12), 0)
            bottomOverlay.setPadding(0, 0, 0, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        bindViews()
        setupMap()
        setupSearch()
        setupVehicleControls()
        setupActionButtons()

        tts = TextToSpeech(this, this)

        NavLocalServer.onZoomRequested = { newZoom ->
            if (newZoom != watchZoom) {
                watchZoom = newZoom
                pushPayload(active = isNavigating, forceMapRender = true)
            }
        }
        NavLocalServer.start()
        requestPermissionsAndStart()
        uiHandler.post(statusTicker)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun bindViews() {
        mapView = findViewById(R.id.mapView)
        etSearch = findViewById(R.id.etSearch)
        btnClearSearch = findViewById(R.id.btnClearSearch)
        lvSuggestions = findViewById(R.id.lvSuggestions)
        searchCard = findViewById(R.id.searchCard)
        navTopBanner = findViewById(R.id.navTopBanner)
        tvNavArrow = findViewById(R.id.tvNavArrow)
        tvNavDistance = findViewById(R.id.tvNavDistance)
        tvNavInstruction = findViewById(R.id.tvNavInstruction)
        btnVoiceToggle = findViewById(R.id.btnVoiceToggle)
        btnMapTheme = findViewById(R.id.btnMapTheme)
        idleBottomBar = findViewById(R.id.idleBottomBar)
        tvIdleStatus = findViewById(R.id.tvIdleStatus)
        routePreviewSheet = findViewById(R.id.routePreviewSheet)
        tvPreviewTitle = findViewById(R.id.tvPreviewTitle)
        tvPreviewSummary = findViewById(R.id.tvPreviewSummary)
        tvPreviewNote = findViewById(R.id.tvPreviewNote)
        cbAvoidTolls = findViewById(R.id.cbAvoidTolls)
        altRoutesContainer = findViewById(R.id.altRoutesContainer)
        chipCar = findViewById(R.id.chipCar)
        chipMotor = findViewById(R.id.chipMotor)
        chipWalk = findViewById(R.id.chipWalk)
        chipBus = findViewById(R.id.chipBus)
        activeNavBottomBar = findViewById(R.id.activeNavBottomBar)
        tvActiveEta = findViewById(R.id.tvActiveEta)
        tvActiveMeta = findViewById(R.id.tvActiveMeta)
    }

    private fun setupMap() {
        mapView.setTileSource(TileSourceFactory.MAPNIK)
        applyMapTheme()
        mapView.setMultiTouchControls(true)
        mapView.controller.setZoom(16.0)
        mapView.controller.setCenter(currentLocation)

        userMarker = Marker(mapView).apply {
            position = currentLocation
            title = "Posisi Anda"
            icon = createUserDotDrawable()
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        }
        mapView.overlays.add(userMarker)

        val eventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                lvSuggestions.visibility = View.GONE
                hideKeyboard()
                return false
            }

            override fun longPressHelper(p: GeoPoint?): Boolean {
                if (p != null && !isNavigating) {
                    lvSuggestions.visibility = View.GONE
                    hideKeyboard()
                    openRoutePreview(p, "Titik di Peta (%.4f, %.4f)".format(p.latitude, p.longitude))
                }
                return true
            }
        })
        mapView.overlays.add(eventsOverlay)
    }

    private fun createUserDotDrawable(): BitmapDrawable {
        val sz = dp(28)
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = sz / 2f
        c.drawCircle(r, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4400E5FF")
        })
        c.drawCircle(r, r, r * 0.56f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
        })
        c.drawCircle(r, r, r * 0.42f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00E676")
        })
        return BitmapDrawable(resources, bmp)
    }

    private fun applyMapTheme() {
        val overlay = mapView.overlayManager.tilesOverlay
        if (darkMapMode) {
            overlay.setColorFilter(NavMapRenderer.createDarkMapColorFilter())
            overlay.loadingBackgroundColor = Color.parseColor("#0D1520")
            overlay.loadingLineColor = Color.parseColor("#1B2A3B")
        } else {
            overlay.setColorFilter(null)
            overlay.loadingBackgroundColor = Color.parseColor("#E8ECEF")
            overlay.loadingLineColor = Color.parseColor("#CFD8DC")
        }
        btnMapTheme.text = if (darkMapMode) "🌙" else "☀️"
        mapView.invalidate()
    }

    private fun setupSearch() {
        suggestionAdapter = SuggestionAdapter()
        lvSuggestions.adapter = suggestionAdapter

        lvSuggestions.setOnItemClickListener { _, _, position, _ ->
            val item = suggestions.getOrNull(position) ?: return@setOnItemClickListener
            lvSuggestions.visibility = View.GONE
            hideKeyboard()
            etSearch.setText(item.name)
            saveRecentPlace(item)
            openRoutePreview(item.location, item.name)
        }

        etSearch.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && etSearch.text.isNullOrBlank()) {
                showRecentSearches()
            }
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim().orEmpty()
                btnClearSearch.visibility = if (q.isNotEmpty()) View.VISIBLE else View.GONE
                pendingSearchRunnable?.let { uiHandler.removeCallbacks(it) }
                if (q.length < 2) {
                    if (etSearch.hasFocus() && q.isEmpty()) showRecentSearches()
                    else lvSuggestions.visibility = View.GONE
                    return
                }
                val r = Runnable { fetchAutocomplete(q) }
                pendingSearchRunnable = r
                uiHandler.postDelayed(r, 350L)
            }
        })

        etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                executeDirectSearch()
                true
            } else false
        }

        btnClearSearch.setOnClickListener {
            etSearch.setText("")
            lvSuggestions.visibility = View.GONE
        }

        findViewById<View>(R.id.btnSearchAction).setOnClickListener {
            executeDirectSearch()
        }
    }

    private fun setupVehicleControls() {
        val chips = mapOf(
            VehicleMode.CAR to chipCar,
            VehicleMode.MOTORCYCLE to chipMotor,
            VehicleMode.WALK to chipWalk,
            VehicleMode.BUS to chipBus
        )
        for ((mode, view) in chips) {
            view.setOnClickListener {
                if (selectedMode != mode) {
                    selectedMode = mode
                    if (mode == VehicleMode.MOTORCYCLE) {
                        avoidTolls = true
                        cbAvoidTolls.isChecked = true
                    }
                    updateVehicleChipUI()
                    recalculatePreviewRoute()
                }
            }
        }
        cbAvoidTolls.isChecked = avoidTolls
        cbAvoidTolls.setOnCheckedChangeListener { _, isChecked ->
            avoidTolls = isChecked
            recalculatePreviewRoute()
        }
        updateVehicleChipUI()
    }

    private fun updateVehicleChipUI() {
        val pairs = listOf(
            VehicleMode.CAR to chipCar,
            VehicleMode.MOTORCYCLE to chipMotor,
            VehicleMode.WALK to chipWalk,
            VehicleMode.BUS to chipBus
        )
        for ((mode, chip) in pairs) {
            val active = mode == selectedMode
            chip.setBackgroundResource(if (active) R.drawable.bg_chip_active else R.drawable.bg_chip_idle)
            chip.setTextColor(if (active) Color.parseColor("#0B0F14") else Color.parseColor("#D9E2EC"))
        }
        cbAvoidTolls.visibility = when (selectedMode) {
            VehicleMode.CAR, VehicleMode.BUS -> View.VISIBLE
            else -> View.GONE
        }
    }

    private fun setupActionButtons() {
        btnMapTheme.setOnClickListener {
            darkMapMode = !darkMapMode
            applyMapTheme()
            Toast.makeText(
                this,
                if (darkMapMode) "Mode Peta Gelap AMOLED (HP & Jam)" else "Mode Peta Terang (HP & Jam)",
                Toast.LENGTH_SHORT
            ).show()
            pushPayload(active = isNavigating, forceMapRender = true)
        }

        findViewById<View>(R.id.btnMyLocation).setOnClickListener {
            requestPermissionsAndStart()
            mapView.controller.animateTo(currentLocation)
            mapView.controller.setZoom(17.0)
            if (!hasLocationFix) {
                Toast.makeText(this, "Menunggu sinyal GPS/Jaringan...", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<View>(R.id.btnGuide).setOnClickListener {
            showGuideDialog()
        }

        btnVoiceToggle.setOnClickListener {
            voiceEnabled = !voiceEnabled
            btnVoiceToggle.text = if (voiceEnabled) "🔊" else "🔇"
            Toast.makeText(this, if (voiceEnabled) "Suara navigasi aktif" else "Suara dibisukan", Toast.LENGTH_SHORT).show()
        }

        findViewById<View>(R.id.btnClosePreview).setOnClickListener {
            closePreview()
        }

        findViewById<Button>(R.id.btnStartNav).setOnClickListener {
            startActiveNavigation()
        }

        findViewById<Button>(R.id.btnShowSteps).setOnClickListener {
            val route = previewRoutes.getOrNull(selectedRouteIdx) ?: return@setOnClickListener
            val items = route.steps.mapIndexed { idx, s ->
                "${idx + 1}. ${s.instruction} (${formatDistance(s.distanceMeters)})"
            }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("Daftar Belokan (${route.mode.label})")
                .setItems(items, null)
                .setPositiveButton("Tutup", null)
                .show()
        }

        findViewById<Button>(R.id.btnStopNav).setOnClickListener {
            stopActiveNavigation()
        }
    }

    private fun fetchAutocomplete(query: String) {
        val seq = ++searchRequestSeq
        thread {
            val bias = if (hasLocationFix) currentLocation else null
            val list = OsmRouter.searchSuggestions(query, bias, limit = 6)
            runOnUiThread {
                if (seq != searchRequestSeq || isNavigating) return@runOnUiThread
                suggestions.clear()
                suggestions.addAll(list)
                suggestionAdapter.notifyDataSetChanged()
                lvSuggestions.visibility = if (suggestions.isNotEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun executeDirectSearch() {
        hideKeyboard()
        val q = etSearch.text.toString().trim()
        if (q.isEmpty()) {
            Toast.makeText(this, "Ketik tujuan terlebih dahulu", Toast.LENGTH_SHORT).show()
            return
        }
        if (suggestions.isNotEmpty()) {
            val first = suggestions[0]
            lvSuggestions.visibility = View.GONE
            saveRecentPlace(first)
            openRoutePreview(first.location, first.name)
            return
        }
        Toast.makeText(this, "Mencari \"$q\"...", Toast.LENGTH_SHORT).show()
        thread {
            val bias = if (hasLocationFix) currentLocation else null
            val list = OsmRouter.searchSuggestions(q, bias, limit = 5)
            runOnUiThread {
                if (list.isEmpty()) {
                    Toast.makeText(this, "Lokasi \"$q\" tidak ditemukan", Toast.LENGTH_SHORT).show()
                } else {
                    lvSuggestions.visibility = View.GONE
                    val first = list[0]
                    saveRecentPlace(first)
                    openRoutePreview(first.location, first.name)
                }
            }
        }
    }

    private fun openRoutePreview(dest: GeoPoint, label: String) {
        previewDest = dest
        previewLabel = label
        tvPreviewTitle.text = label
        tvPreviewSummary.text = "Menghitung rute (${selectedMode.label})..."
        tvPreviewNote.text = if (selectedMode == VehicleMode.MOTORCYCLE) "Menghindari jalan tol otomatis" else "Mencari rute terbaik..."
        altRoutesContainer.removeAllViews()
        idleBottomBar.visibility = View.GONE
        routePreviewSheet.visibility = View.VISIBLE
        recalculatePreviewRoute()
    }

    private fun recalculatePreviewRoute() {
        val dest = previewDest ?: return
        val mode = selectedMode
        val noTolls = avoidTolls || mode == VehicleMode.MOTORCYCLE
        tvPreviewSummary.text = "Menghitung rute ${mode.label}..."
        thread {
            val routes = OsmRouter.fetchRoutes(currentLocation, dest, mode, noTolls)
            runOnUiThread {
                if (previewDest != dest) return@runOnUiThread
                if (routes.isEmpty()) {
                    tvPreviewSummary.text = "Rute tidak ditemukan"
                    tvPreviewNote.text = "Coba ubah titik tujuan atau jenis kendaraan"
                    clearRouteOverlays()
                    return@runOnUiThread
                }
                previewRoutes = routes
                selectedRouteIdx = 0
                renderPreviewRoutesOnMap()
                updatePreviewSummaryUI()
            }
        }
    }

    private fun renderPreviewRoutesOnMap() {
        clearRouteOverlays()
        val dest = previewDest ?: return

        // Draw alternate routes first in muted gray, then selected route on top in bright cyan/blue
        previewRoutes.forEachIndexed { index, r ->
            if (index != selectedRouteIdx) {
                val line = Polyline().apply {
                    setPoints(r.geometry)
                    outlinePaint.color = Color.parseColor("#627D98")
                    outlinePaint.strokeWidth = 9f
                }
                routeLines.add(line)
                mapView.overlays.add(line)
            }
        }
        previewRoutes.getOrNull(selectedRouteIdx)?.let { selected ->
            val line = Polyline().apply {
                setPoints(selected.geometry)
                outlinePaint.color = if (darkMapMode) Color.parseColor("#00E5FF") else Color.parseColor("#1A73E8")
                outlinePaint.strokeWidth = 13f
            }
            routeLines.add(line)
            mapView.overlays.add(line)

            if (selected.geometry.size >= 2) {
                val box = BoundingBox.fromGeoPoints(selected.geometry)
                mapView.zoomToBoundingBox(box, true, 160)
            }
        }

        destMarker?.let { mapView.overlays.remove(it) }
        destMarker = Marker(mapView).apply {
            position = dest
            title = previewLabel
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
        mapView.overlays.add(destMarker)
        mapView.invalidate()
    }

    private fun updatePreviewSummaryUI() {
        val route = previewRoutes.getOrNull(selectedRouteIdx) ?: return
        val etaStr = formatDuration(route.totalDurationSeconds)
        val distStr = formatDistance(route.totalDistanceMeters)
        val arrivalStr = formatArrivalClock(route.totalDurationSeconds)
        tvPreviewSummary.text = "$etaStr  •  $distStr  (Tiba $arrivalStr)"

        val modeHint = when (route.mode) {
            VehicleMode.MOTORCYCLE -> "Rute Motor (Bebas Tol)"
            VehicleMode.CAR -> if (avoidTolls) "Rute Mobil (Hindari Tol)" else "Rute Mobil (Via Jalan Utama/Tol)"
            VehicleMode.WALK -> "Rute Jalan Kaki (Trotoar & Jalur Pejalan)"
            VehicleMode.BUS -> "Koridor Bus / Jalan Arteri Utama"
        }
        tvPreviewNote.text = "$modeHint • ${route.engineUsed}"

        altRoutesContainer.removeAllViews()
        if (previewRoutes.size > 1) {
            previewRoutes.forEachIndexed { idx, r ->
                val chip = TextView(this).apply {
                    text = "Rute ${idx + 1} (${formatDuration(r.totalDurationSeconds)})"
                    textSize = 11f
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                    val isSel = idx == selectedRouteIdx
                    setBackgroundResource(if (isSel) R.drawable.bg_chip_active else R.drawable.bg_chip_idle)
                    setTextColor(if (isSel) Color.parseColor("#0B0F14") else Color.parseColor("#D9E2EC"))
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    if (idx > 0) lp.marginStart = dp(6)
                    layoutParams = lp
                    setOnClickListener {
                        selectedRouteIdx = idx
                        renderPreviewRoutesOnMap()
                        updatePreviewSummaryUI()
                    }
                }
                altRoutesContainer.addView(chip)
            }
        }
    }

    private fun closePreview() {
        previewDest = null
        previewRoutes = emptyList()
        clearRouteOverlays()
        destMarker?.let { mapView.overlays.remove(it) }
        destMarker = null
        mapView.invalidate()
        routePreviewSheet.visibility = View.GONE
        idleBottomBar.visibility = View.VISIBLE
    }

    private fun startActiveNavigation() {
        val route = previewRoutes.getOrNull(selectedRouteIdx) ?: return
        val dest = previewDest ?: return

        activeRoute = route
        activeDestination = dest
        activeDestLabel = previewLabel
        currentStepIndex = 0
        isNavigating = true
        lastSpokenKey = ""

        searchCard.visibility = View.GONE
        lvSuggestions.visibility = View.GONE
        routePreviewSheet.visibility = View.GONE
        idleBottomBar.visibility = View.GONE
        navTopBanner.visibility = View.VISIBLE
        activeNavBottomBar.visibility = View.VISIBLE

        renderPreviewRoutesOnMap()
        mapView.controller.setZoom(17.5)
        mapView.controller.animateTo(currentLocation)

        startNavServiceSafely("Navigasi (${route.mode.shortLabel}) ke $activeDestLabel")
        speak("Memulai navigasi ${route.mode.label} menuju $activeDestLabel")
        pushPayload(active = true, forceMapRender = true)
    }

    private fun stopActiveNavigation() {
        isNavigating = false
        activeRoute = null
        activeDestination = null
        activeDestLabel = ""
        previewDest = null
        previewRoutes = emptyList()
        clearRouteOverlays()
        destMarker?.let { mapView.overlays.remove(it) }
        destMarker = null
        mapView.invalidate()

        navTopBanner.visibility = View.GONE
        activeNavBottomBar.visibility = View.GONE
        routePreviewSheet.visibility = View.GONE
        searchCard.visibility = View.VISIBLE
        idleBottomBar.visibility = View.VISIBLE

        pushPayload(active = false, forceMapRender = true)
        NavForegroundService.stop(this)
        NavLocalServer.start()
        refreshStatusLabels()
    }

    private fun clearRouteOverlays() {
        for (line in routeLines) {
            mapView.overlays.remove(line)
        }
        routeLines.clear()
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
        if (firstFix || isNavigating) {
            mapView.controller.animateTo(currentLocation)
        }
        if (firstFix && !isNavigating && previewDest == null) {
            mapView.controller.setZoom(16.5)
        }
        mapView.invalidate()

        pushPayload(active = isNavigating, forceMapRender = firstFix)
        refreshStatusLabels()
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
                put("vehicle", selectedMode.shortLabel)
                put("arrivalTime", "")
                put("zoom", watchZoom)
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

        val (closestIdx, distToRoute) = OsmRouter.findClosestPoint(currentLocation, route.geometry)
        val dest = activeDestination
        val now = System.currentTimeMillis()
        if (distToRoute > 65.0 && dest != null && (now - lastRerouteMs) > 10000L) {
            lastRerouteMs = now
            rerouteActive(dest)
            return
        }

        // Advance step robustly using both polyline progress & physical proximity
        for (idx in (route.steps.size - 1) downTo (currentStepIndex + 1)) {
            val step = route.steps[idx]
            if (closestIdx >= step.shapeIndex || currentLocation.distanceToAsDouble(step.location) < 30.0) {
                currentStepIndex = idx
                break
            }
        }

        val currentStep = route.steps[currentStepIndex]
        val nextStep = route.steps.getOrNull(currentStepIndex + 1) ?: currentStep

        // Accurate single-ruler polyline distance to next turn
        val traveled = route.cumulativeMeters.getOrElse(closestIdx) { 0.0 }
        val nextStepCum = route.cumulativeMeters.getOrElse(nextStep.shapeIndex) { traveled }
        val polyDistToTurn = (nextStepCum - traveled).coerceAtLeast(0.0)
        val directDist = currentLocation.distanceToAsDouble(nextStep.location)
        val distToTurn = if (polyDistToTurn > 1.0) polyDistToTurn else directDist

        val totalGeomDist = route.cumulativeMeters.lastOrNull() ?: route.totalDistanceMeters
        val remainingDist = (totalGeomDist - traveled).coerceAtLeast(directDist)
        val progressRatio = if (totalGeomDist > 1.0) (remainingDist / totalGeomDist).coerceIn(0.0, 1.0) else 0.0
        val remainingTime = route.totalDurationSeconds * progressRatio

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

        val maneuver = nextStep.maneuver
        val arrivalStr = formatArrivalClock(remainingTime)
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
            put("nextStreet", nextStep.streetName.ifBlank { nextStep.instruction })
            put("vehicle", route.mode.shortLabel)
            put("arrivalTime", arrivalStr)
            put("zoom", watchZoom)
            put("heading", effectiveHeading)
            put("mapSeq", NavLocalServer.getMapSeq())
            put("routePoints", miniMapPoints)
        }
        NavLocalServer.updatePayload(json.toString())

        maybeRenderMapImage(currentLocation, effectiveHeading, route.geometry, forceMapRender)
        handleVoiceGuidance(nextStep, distToTurn)

        runOnUiThread {
            tvNavArrow.text = maneuverGlyph(maneuver)
            tvNavDistance.text = formatDistance(distToTurn)
            tvNavInstruction.text = nextStep.instruction
            tvActiveEta.text = "${formatDuration(remainingTime)} (${formatDistance(remainingDist)})"
            val watchLabel = if (NavLocalServer.isWatchConnected()) "⌚ Balance 2 ✓" else "⌚ Menunggu"
            tvActiveMeta.text = "Tiba $arrivalStr • $currentSpeedKmh km/j • ${route.mode.shortLabel} • $watchLabel"
        }
    }

    private fun rerouteActive(dest: GeoPoint) {
        val mode = activeRoute?.mode ?: selectedMode
        val noTolls = avoidTolls || mode == VehicleMode.MOTORCYCLE
        speak("Menghitung ulang rute")
        thread {
            val routes = OsmRouter.fetchRoutes(currentLocation, dest, mode, noTolls)
            val best = routes.firstOrNull() ?: return@thread
            activeRoute = best
            currentStepIndex = 0
            previewRoutes = routes
            selectedRouteIdx = 0
            runOnUiThread { renderPreviewRoutesOnMap() }
            pushPayload(active = true, forceMapRender = true)
        }
    }

    private fun handleVoiceGuidance(nextStep: NavStep, distToTurn: Double) {
        if (!voiceEnabled || !ttsReady) return
        val baseKey = "${nextStep.shapeIndex}_${nextStep.maneuver}"
        when {
            nextStep.maneuver == "arrive" && distToTurn <= 35.0 && lastSpokenKey != "${baseKey}_arr" -> {
                lastSpokenKey = "${baseKey}_arr"
                speak("Anda telah tiba di tujuan")
            }
            distToTurn <= 45.0 && lastSpokenKey != "${baseKey}_45" -> {
                lastSpokenKey = "${baseKey}_45"
                speak(nextStep.instruction)
            }
            distToTurn in 120.0..180.0 && lastSpokenKey != "${baseKey}_150" && lastSpokenKey != "${baseKey}_45" -> {
                lastSpokenKey = "${baseKey}_150"
                speak("Dalam 150 meter, ${nextStep.instruction}")
            }
        }
    }

    private fun speak(text: String) {
        if (!voiceEnabled || !ttsReady) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nav_${System.currentTimeMillis()}")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale("id", "ID"))
            ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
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
        val rawDiff = abs(headingDeg - lastMapHeading) % 360.0
        val headingDiff = if (rawDiff > 180.0) 360.0 - rawDiff else rawDiff
        val rotated = lastMapHeading < -100.0 || headingDiff >= 18.0
        val zoomChanged = watchZoom != lastMapZoom
        val themeChanged = darkMapMode != lastMapDark
        val elapsed = now - lastMapRenderMs

        if (!force && !zoomChanged && !themeChanged && ((!moved && !rotated) || elapsed < 3000L)) {
            return
        }

        isRenderingMap = true
        lastMapRenderMs = now
        lastMapPos = GeoPoint(userPos.latitude, userPos.longitude)
        lastMapHeading = headingDeg
        lastMapZoom = watchZoom
        lastMapDark = darkMapMode

        val z = watchZoom
        val dark = darkMapMode
        thread(isDaemon = true, name = "NavMapRender") {
            try {
                val png = NavMapRenderer.renderMapPng(userPos, headingDeg, routeGeom, zoom = z, darkMode = dark)
                if (png != null && png.isNotEmpty()) {
                    NavLocalServer.updateMapPng(png)
                    pushPayload(active = isNavigating, forceMapRender = false)
                }
            } finally {
                isRenderingMap = false
            }
        }
    }

    private fun refreshStatusLabels() {
        val watchBadge = if (NavLocalServer.isWatchConnected()) "⌚ Balance 2 Terhubung ✓" else "⌚ Menunggu Balance 2"
        val gpsBadge = if (hasLocationFix) "GPS Aktif" else "Mencari GPS..."
        tvIdleStatus.text = "$watchBadge • $gpsBadge • Tekan lama peta / cari"
    }

    private fun showRecentSearches() {
        val prefs = getSharedPreferences("nav_recent", Context.MODE_PRIVATE)
        val raw = prefs.getString("items", "[]") ?: "[]"
        val arr = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        suggestions.clear()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val pt = GeoPoint(o.getDouble("lat"), o.getDouble("lon"))
            suggestions.add(
                PlaceSuggestion(
                    name = o.getString("name"),
                    subtitle = "Riwayat • " + o.optString("sub", ""),
                    location = pt,
                    distanceMeters = if (hasLocationFix) currentLocation.distanceToAsDouble(pt) else null
                )
            )
        }
        suggestionAdapter.notifyDataSetChanged()
        lvSuggestions.visibility = if (suggestions.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun saveRecentPlace(item: PlaceSuggestion) {
        val prefs = getSharedPreferences("nav_recent", Context.MODE_PRIVATE)
        val raw = prefs.getString("items", "[]") ?: "[]"
        val old = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        val updated = JSONArray()
        updated.put(JSONObject().apply {
            put("name", item.name)
            put("sub", item.subtitle.removePrefix("Riwayat • "))
            put("lat", item.location.latitude)
            put("lon", item.location.longitude)
        })
        for (i in 0 until old.length()) {
            val o = old.getJSONObject(i)
            if (o.optString("name") != item.name && updated.length() < 6) {
                updated.put(o)
            }
        }
        prefs.edit().putString("items", updated.toString()).apply()
    }

    private fun requestPermissionsAndStart() {
        val needed = mutableListOf<String>()
        val fine = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 1001)
        }
        if (fine || coarse) {
            startLocationUpdates()
            startNavServiceSafely("Siap terhubung ke Amazfit Balance 2")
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
        try { locationManager.removeUpdates(this) } catch (_: Exception) {}

        val providers = mutableListOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            providers.add(0, LocationManager.FUSED_PROVIDER)
        }

        var bestLast: Location? = null
        for (provider in providers) {
            try {
                if (locationManager.isProviderEnabled(provider)) {
                    locationManager.requestLocationUpdates(provider, 1000L, 2f, this)
                }
                val last = locationManager.getLastKnownLocation(provider)
                if (last != null && (bestLast == null || last.time > bestLast.time)) {
                    bestLast = last
                }
            } catch (_: Exception) {}
        }
        bestLast?.let { onLocationChanged(it) }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001) {
            val granted = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                startLocationUpdates()
                startNavServiceSafely("Siap terhubung ke Amazfit Balance 2")
            }
        }
    }

    private fun showGuideDialog() {
        AlertDialog.Builder(this)
            .setTitle("Panduan Amazfit Nav")
            .setMessage(
                """
                1. Ketik tujuan di kolom pencarian atas — daftar saran tempat muncul otomatis seperti Google Maps (atau tekan lama titik di peta).
                2. Pilih kendaraan: Mobil, Motor (otomatis hindari tol), Jalan Kaki, atau Bus, lalu bandingkan rute alternatif.
                3. Tekan "▶ Mulai Navigasi" untuk panduan suara Bahasa Indonesia & sinkronisasi real-time ke Amazfit Balance 2.
                4. Gunakan tombol 🌙/☀️ untuk mengganti Peta Gelap AMOLED atau Terang (otomatis sinkron ke jam).
                5. Di jam Amazfit Balance 2, tekan tombol + / - untuk zoom peta langsung dari pergelangan tangan.
                """.trimIndent()
            )
            .setPositiveButton("Mengerti", null)
            .show()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        currentFocus?.let { imm.hideSoftInputFromWindow(it.windowToken, 0) }
    }

    private fun formatDistance(meters: Double): String {
        return if (meters >= 1000.0) String.format(Locale.US, "%.1f km", meters / 1000.0)
        else "${meters.toInt()} m"
    }

    private fun formatDuration(seconds: Double): String {
        val mins = (seconds / 60.0).toInt().coerceAtLeast(1)
        return if (mins >= 60) "${mins / 60} j ${mins % 60} mnt" else "$mins mnt"
    }

    private fun formatArrivalClock(secondsFromNow: Double): String {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        return fmt.format(Date(System.currentTimeMillis() + (secondsFromNow * 1000).toLong()))
    }

    private fun maneuverGlyph(m: String): String = when (m) {
        "turn-left" -> "↰"
        "turn-right" -> "↱"
        "sharp-left" -> "↙"
        "sharp-right" -> "↘"
        "slight-left" -> "↖"
        "slight-right" -> "↗"
        "uturn" -> "↶"
        "roundabout" -> "⟲"
        "arrive" -> "⚑"
        else -> "↑"
    }

    inner class SuggestionAdapter : BaseAdapter() {
        override fun getCount(): Int = suggestions.size
        override fun getItem(position: Int): PlaceSuggestion = suggestions[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val v = convertView ?: LayoutInflater.from(this@MainActivity)
                .inflate(R.layout.item_suggestion, parent, false)
            val item = suggestions[position]
            v.findViewById<TextView>(R.id.tvPlaceName).text = item.name
            v.findViewById<TextView>(R.id.tvPlaceSub).text = item.subtitle
            val distTv = v.findViewById<TextView>(R.id.tvPlaceDist)
            distTv.text = item.distanceMeters?.let { formatDistance(it) } ?: ""
            return v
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
        uiHandler.removeCallbacks(statusTicker)
        tts?.stop()
        tts?.shutdown()
        if (::locationManager.isInitialized) {
            locationManager.removeUpdates(this)
        }
        if (!isNavigating) {
            NavForegroundService.stop(this)
            NavLocalServer.stop()
        }
    }
}
