package ru.gorodskie.istorii

import android.content.res.AssetManager
import android.graphics.Path
import android.util.LruCache
import androidx.compose.ui.geometry.Offset
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.floor

data class MapTile(val level: Int, val x: Int, val y: Int) {
    val side get() = 4096 shr (2 * level)
}
data class Window(val level: Int, val left: Int, val top: Int, val right: Int, val bottom: Int) {
    companion object {
        fun visible(frame: Frame, w: Float, h: Float, zoom: Float): Window {
            val level = when {
                zoom < .085f -> 0
                zoom < .44f -> 1
                else -> 2
            }
            val side = 4096 shr (2 * level)
            fun index(v: Float) = floor(v / side).toInt()
            val a = frame.world(Offset.Zero)
            val b = frame.world(Offset(w, h))
            return Window(level, index(a.x), index(a.y), index(b.x), index(b.y))
        }
    }
}

data class MapLabel(val kind: Int, val point: Pixel, val angle: Int, val name: String)
data class TileContent(val paths: Array<Path?>, val labels: List<MapLabel>, val bytes: Int)
private data class Entry(val offset: Long, val length: Int)

/** Only the directory and recently visible geometry stay in memory. */
class CityAtlas(private val assets: AssetManager) {
    private val cache = object : LruCache<MapTile, TileContent>(6 * 1024 * 1024) {
        override fun sizeOf(key: MapTile, value: TileContent) = value.bytes
    }
    private val index = DataInputStream(assets.open("spb.city").buffered()).use { input ->
        require(input.readInt() == 0x53504231)
        val count = input.readInt()
        val base = 8L + count * 13L
        buildMap {
            repeat(count) {
                val key = MapTile(input.readUnsignedByte(), input.readShort().toInt(), input.readShort().toInt())
                put(key, Entry(base + input.readInt(), input.readInt()))
            }
        }
    }

    suspend fun load(window: Window): List<TileContent> {
        val result = mutableListOf<TileContent>()
        for (x in window.left..window.right) for (y in window.top..window.bottom) {
            currentCoroutineContext().ensureActive()
            val key = MapTile(window.level, x, y)
            val entry = index[key] ?: continue
            val tile = cache.get(key) ?: read(key, entry).also { cache.put(key, it) }
            result.add(tile)
        }
        return result
    }

    private fun read(key: MapTile, entry: Entry): TileContent {
        val compressed = ByteArray(entry.length)
        assets.open("spb.city", AssetManager.ACCESS_RANDOM).use {
            var remaining = entry.offset
            while (remaining > 0) {
                val n = it.skip(remaining)
                check(n > 0)
                remaining -= n
            }
            DataInputStream(it).readFully(compressed)
        }
        val originX = key.x * key.side
        val originY = key.y * key.side
        val units = when (key.level) { 0 -> 1f; 1 -> 3f; else -> 8f }
        val paths = arrayOfNulls<Path>(11)
        val labels = mutableListOf<MapLabel>()
        var bytes = 256
        DataInputStream(GZIPInputStream(ByteArrayInputStream(compressed)).buffered()).use { input ->
            while (true) {
                val tag = input.read()
                if (tag == -1) break
                if (tag >= 32) {
                    val point = Pixel(originX + input.readUnsignedShort() / 8f, originY + input.readUnsignedShort() / 8f)
                    val rotation = input.readByte().toInt()
                    val text = ByteArray(input.uint())
                    input.readFully(text)
                    labels.add(MapLabel(tag - 32, point, rotation, String(text, Charsets.UTF_8)))
                    bytes += 120 + text.size
                } else {
                    val path = paths[tag] ?: Path().also { paths[tag] = it }
                    var x = 0
                    var y = 0
                    val count = input.uint()
                    repeat(count) { i ->
                        x += input.delta()
                        y += input.delta()
                        if (i == 0) path.moveTo(originX + x / units, originY + y / units)
                        else path.lineTo(originX + x / units, originY + y / units)
                    }
                    if (tag <= 3) path.close()
                    bytes += count * 16 + 32
                }
            }
        }
        return TileContent(paths, labels, bytes)
    }

    private fun InputStream.uint(): Int {
        var result = 0
        for (shift in 0..28 step 7) {
            val byte = read()
            require(byte >= 0)
            result = result or ((byte and 127) shl shift)
            if (byte < 128) return result
        }
        error("Повреждён фрагмент карты")
    }

    private fun InputStream.delta(): Int {
        val z = uint()
        return (z ushr 1) xor -(z and 1)
    }
}
