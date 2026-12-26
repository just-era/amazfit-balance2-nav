package id.amazfit.navcompanion

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint

data class SavedPlace(
    val name: String,
    val subtitle: String,
    val lat: Double,
    val lon: Double
) {
    fun toGeoPoint(): GeoPoint = GeoPoint(lat, lon)

    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("sub", subtitle)
        put("lat", lat)
        put("lon", lon)
    }

    companion object {
        fun fromJson(o: JSONObject): SavedPlace = SavedPlace(
            name = o.optString("name", "Tempat"),
            subtitle = o.optString("sub", ""),
            lat = o.getDouble("lat"),
            lon = o.getDouble("lon")
        )
    }
}

object SavedPlacesManager {

    private const val PREF_NAME = "amazfit_nav_prefs"
    private const val KEY_HOME = "place_home"
    private const val KEY_WORK = "place_work"
    private const val KEY_FAVS = "place_favorites"
    private const val KEY_SPEED_LIMIT = "speed_limit_mode" // -1 = Auto OSM, 0 = Off, >0 = custom km/h
    private const val KEY_GTR1_NOTIF = "gtr1_turn_notifications"
    private const val KEY_HUAWEI_ENABLED = "huawei_wear_enabled"
    private const val KEY_HUAWEI_PKG = "huawei_watch_pkg"
    private const val KEY_HUAWEI_FP = "huawei_watch_fingerprint"
    private const val KEY_AUTO_SCREEN_OFF = "watch_auto_screen_off"
    private const val KEY_NORTH_UP_LOCK = "map_north_up_lock"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getHome(ctx: Context): SavedPlace? {
        val raw = prefs(ctx).getString(KEY_HOME, null) ?: return null
        return try { SavedPlace.fromJson(JSONObject(raw)) } catch (_: Exception) { null }
    }

    fun setHome(ctx: Context, place: SavedPlace?) {
        prefs(ctx).edit().apply {
            if (place == null) remove(KEY_HOME) else putString(KEY_HOME, place.toJson().toString())
        }.apply()
    }

    fun getWork(ctx: Context): SavedPlace? {
        val raw = prefs(ctx).getString(KEY_WORK, null) ?: return null
        return try { SavedPlace.fromJson(JSONObject(raw)) } catch (_: Exception) { null }
    }

    fun setWork(ctx: Context, place: SavedPlace?) {
        prefs(ctx).edit().apply {
            if (place == null) remove(KEY_WORK) else putString(KEY_WORK, place.toJson().toString())
        }.apply()
    }

    fun getFavorites(ctx: Context): List<SavedPlace> {
        val raw = prefs(ctx).getString(KEY_FAVS, "[]") ?: "[]"
        val out = mutableListOf<SavedPlace>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                out.add(SavedPlace.fromJson(arr.getJSONObject(i)))
            }
        } catch (_: Exception) {}
        return out
    }

    fun addFavorite(ctx: Context, place: SavedPlace) {
        val list = getFavorites(ctx).filterNot { it.name.equals(place.name, ignoreCase = true) }.toMutableList()
        list.add(0, place)
        saveFavorites(ctx, list.take(20))
    }

    fun removeFavorite(ctx: Context, name: String) {
        val list = getFavorites(ctx).filterNot { it.name.equals(name, ignoreCase = true) }
        saveFavorites(ctx, list)
    }

    fun isFavorite(ctx: Context, name: String): Boolean {
        return getFavorites(ctx).any { it.name.equals(name, ignoreCase = true) }
    }

    private fun saveFavorites(ctx: Context, list: List<SavedPlace>) {
        val arr = JSONArray()
        for (p in list) arr.put(p.toJson())
        prefs(ctx).edit().putString(KEY_FAVS, arr.toString()).apply()
    }

    /** -1 = Auto (OSM/Valhalla), 0 = Off, >0 = fixed km/h limit (40, 50, 60, 80, 100) */
    fun getSpeedLimitSetting(ctx: Context): Int = prefs(ctx).getInt(KEY_SPEED_LIMIT, -1)

    fun setSpeedLimitSetting(ctx: Context, value: Int) {
        prefs(ctx).edit().putInt(KEY_SPEED_LIMIT, value).apply()
    }

    fun isGtr1NotifEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_GTR1_NOTIF, false)

    fun setGtr1NotifEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_GTR1_NOTIF, enabled).apply()
    }

    fun isHuaweiEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_HUAWEI_ENABLED, false)

    fun setHuaweiEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_HUAWEI_ENABLED, enabled).apply()
    }

    fun getHuaweiWatchPkg(ctx: Context): String =
        prefs(ctx).getString(KEY_HUAWEI_PKG, "id.amazfit.navcompanion") ?: "id.amazfit.navcompanion"

    fun setHuaweiWatchPkg(ctx: Context, pkg: String) {
        prefs(ctx).edit().putString(KEY_HUAWEI_PKG, pkg.trim().ifEmpty { "id.amazfit.navcompanion" }).apply()
    }

    fun getHuaweiWatchFingerprint(ctx: Context): String =
        prefs(ctx).getString(KEY_HUAWEI_FP, "") ?: ""

    fun setHuaweiWatchFingerprint(ctx: Context, fp: String) {
        prefs(ctx).edit().putString(KEY_HUAWEI_FP, fp.trim()).apply()
    }

    /** Battery-saver mode: watch dims/turns screen off on straight stretches and wakes on turn alerts. */
    fun isAutoScreenOffEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_AUTO_SCREEN_OFF, true)

    fun setAutoScreenOffEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_AUTO_SCREEN_OFF, enabled).apply()
    }

    /** When true, map stays locked North-Up (0°) and user arrow rotates; when false, map rotates Heading-Up. */
    fun isNorthUpLocked(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_NORTH_UP_LOCK, false)

    fun setNorthUpLocked(ctx: Context, locked: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_NORTH_UP_LOCK, locked).apply()
    }
}
