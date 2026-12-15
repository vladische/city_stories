package ru.gorodskie.istorii

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.*

data class GeoPoint(val latitude: Double, val longitude: Double) {
    fun label() = String.format(Locale.ROOT, "%.6f, %.6f", latitude, longitude)
}
data class Pixel(val x: Float, val y: Float)

// The bundled OSM excerpt uses a north-up Mercator projection in a 400 by 450 viewBox.
object CityMap {
    const val WIDTH = 400f
    const val HEIGHT = 450f
    private const val WEST = 30.29931
    private const val NORTH = 59.94143
    private const val SCALE = 400.0 / 0.01962
    private fun mercator(lat: Double) = asinh(tan(Math.toRadians(lat)))

    fun metersPerUnit(at: Pixel): Double =
        111319.49 * cos(Math.toRadians(coordinates(at).latitude)) / SCALE

    fun pixel(point: GeoPoint) = Pixel(
        ((point.longitude - WEST) * SCALE).toFloat(),
        (Math.toDegrees(mercator(NORTH) - mercator(point.latitude)) * SCALE).toFloat()
    )
    fun coordinates(pixel: Pixel) = GeoPoint(
        Math.toDegrees(atan(sinh(mercator(NORTH) - Math.toRadians(pixel.y / SCALE)))),
        WEST + pixel.x / SCALE
    )
}

data class Story(
    val id: String, val revision: Int, val number: String, val title: String, val site: String,
    val tag: String, val year: Int, val point: GeoPoint, val paragraphs: List<String>,
    val source: String, val url: String, val poster: Int, val audio: Int,
    val photoPage: String, val credit: String, val license: String, val licenseUrl: String
)

class OfflineCatalog(private val context: Context) {
    private val files = mapOf(
        "column" to (R.drawable.poster_column to R.raw.story_column),
        "tram" to (R.drawable.poster_tram to R.raw.story_tram),
        "horse" to (R.drawable.poster_horse to R.raw.story_horse),
        "cathedral" to (R.drawable.poster_cathedral to R.raw.story_cathedral),
        "nikolai" to (R.drawable.poster_nikolai to R.raw.story_nikolai)
    )

    private fun text(file: String) = context.assets.open(file).bufferedReader().use { it.readText() }

    fun mapLayers(): Map<String, String> {
        val map = JSONObject(text("map.json")).getJSONObject("map")
        return map.keys().asSequence().associateWith { map.getString(it) }
    }

    fun load(): List<Story> {
        val items = JSONArray(text("stories.json"))
        return List(items.length()) { index ->
            val item = items.getJSONObject(index)
            val id = item.getString("id")
            val (cover, audio) = files.getValue(id)
            val paragraphs = item.getJSONArray("paragraphs")
            val photo = item.getJSONObject("photo")
            Story(
                id, item.getInt("revision"), (index + 1).toString().padStart(2, '0'),
                item.getString("title"), item.getString("site"), item.getString("tag"),
                item.getInt("year"), GeoPoint(item.getDouble("lat"), item.getDouble("lon")),
                List(paragraphs.length()) { paragraphs.getString(it) },
                item.getString("source"), item.getString("url"), cover, audio,
                photo.getString("page"), photo.getString("author"),
                photo.getString("license"), photo.getString("licenseUrl")
            )
        }
    }
}
