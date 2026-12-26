package id.amazfit.navcompanion

import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import org.osmdroid.tileprovider.ExpirableBitmapDrawable
import org.osmdroid.tileprovider.modules.MapTileModuleProviderBase
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.util.MapTileIndex

/**
 * Direct in-process osmdroid tile provider backed by NavMapRenderer's shared disk cache
 * (filesDir/offline_tiles) + 4-mirror HTTPS fallback (OSM -> Carto Voyager -> OSM DE -> ArcGIS).
 *
 * Eliminates HTTP 127.0.0.1 loopback, SqlTileWriter Scoped Storage issues, and VPN/proxy interference,
 * and works seamlessly offline (including Airplane Mode) since getUsesDataConnection() is false.
 */
class SharedTileModuleProvider : MapTileModuleProviderBase(6, 48) {

    private val loader = object : TileLoader() {
        override fun loadTile(pMapTileIndex: Long): Drawable? {
            val z = MapTileIndex.getZoom(pMapTileIndex)
            val x = MapTileIndex.getX(pMapTileIndex)
            val y = MapTileIndex.getY(pMapTileIndex)
            val bytes = NavMapRenderer.getOrFetchTileBytes(z, x, y, allowNetwork = true) ?: return null
            val bmp = try {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (_: Throwable) {
                null
            } ?: return null
            return ExpirableBitmapDrawable(bmp)
        }
    }

    override fun getUsesDataConnection(): Boolean = false

    override fun getName(): String = "AmazfitSharedTileProvider"

    override fun getThreadGroupName(): String = "amazfit_tiles"

    override fun getTileLoader(): TileLoader = loader

    override fun getMinimumZoomLevel(): Int = 0

    override fun getMaximumZoomLevel(): Int = 19

    override fun setTileSource(tileSource: ITileSource?) {
        // Tile fetching is handled directly by NavMapRenderer with shared offline cache
    }
}
