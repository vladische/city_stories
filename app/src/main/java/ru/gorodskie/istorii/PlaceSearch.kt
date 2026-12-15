package ru.gorodskie.istorii

import android.content.res.AssetManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.zip.GZIPInputStream

data class Place(val kind: Int, val title: String, val point: Pixel) {
    val zoom get() = when (kind) {
        20, 21 -> .2f
        22, 26 -> .55f
        25, 28 -> 2f
        else -> 1f
    }
    val type get() = when (kind) {
        20, 21 -> "Город или район"
        22 -> "Местность"
        23 -> "Метро"
        24 -> "Памятник"
        25 -> "Адрес"
        26 -> "Парк или сквер"
        27 -> "Улица"
        else -> "Координаты"
    }
}

private val split = Regex("[^а-яa-z0-9]+")
private fun normalize(input: String) = input.lowercase().replace('ё','е')
private val suggestions = listOf("Кронштадт", "Пушкин", "Петергоф", "Купчино", "Сестрорецк", "Колпино", "Зеленогорск")

/** The address file is loaded only while searching, separately from the map tiles. */
class PlaceIndex(assets: AssetManager) {
    private val lines = GZIPInputStream(assets.open("places.idx")).bufferedReader().use { it.readText() }

    suspend fun find(query: String, origin: Pixel): List<Place> {
        val raw = query.trim()
        val ll = raw.split(Regex("[,;\\s]+"))
        if (ll.size == 2) {
            val lat = ll[0].toDoubleOrNull()
            val lon = ll[1].toDoubleOrNull()
            if (lat != null && lon != null) {
                val point = GeoPoint(lat,lon)
                val px = CityMap.pixel(point)
                return if (lat in 59.0..61.0 && Camera.contains(px))
                    listOf(Place(28,point.label(),px)) else emptyList()
            }
        }
        val key = normalize(raw)
        val words = split.split(key).filterNot { it in listOf("", "д", "дом", "ул", "пр", "метро") }
        val hits = mutableListOf<Pair<Double, Place>>()
        var i = 0
        for (line in lines.lineSequence()) {
            if (++i % 1024 == 0) currentCoroutineContext().ensureActive()
            if (line.isBlank()) continue
            val start = line.lastIndexOf('\t') + 1
            if (key.isEmpty() && !line.startsWith("20\t") && !line.startsWith("21\t") && !line.startsWith("22\t")) continue
            val name = line.substring(start)
            val shortcut = if (key.isEmpty()) suggestions.indexOf(name) else -1
            if (key.isEmpty() && shortcut < 0) continue
            val text = normalize(name)
            if (key.isNotEmpty() && (words.isEmpty() || words.any { !text.contains(it) })) continue
            val fields = line.substring(0,start-1).split('\t')
            val kind = fields[0].toInt()
            if (key.startsWith("метро ") && kind != 23) continue
            val p = Pixel(fields[1].toFloat()/8, fields[2].toFloat()/8)
            if (!Camera.contains(p)) continue
            val distance = kotlin.math.hypot((origin.x-p.x).toDouble(),(origin.y-p.y).toDouble())
            val score = when {
                shortcut >= 0 -> shortcut * 10.0
                text == key -> -100.0
                text.endsWith(" " + words.last()) && words.last().first().isDigit() -> 0.0
                kind == 25 -> 50.0
                text.startsWith(words.first()) -> 10.0
                else -> 20.0
            } + name.length * .1 + distance / 6000
            hits.add(score to Place(kind, name, p))
            if (hits.size >= 100) {
                hits.sortBy { it.first }
                hits.subList(30,hits.size).clear()
            }
        }
        return hits.sortedBy { it.first }.map { it.second }.distinctBy { it.title to it.point }.take(24)
    }
}

@Composable
fun PlaceSearch(origin: Pixel, onDismiss: () -> Unit, onResult: (Place) -> Unit) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val index by produceState<PlaceIndex?>(null) {
        value = withContext(Dispatchers.IO) { PlaceIndex(context.assets) }
    }
    val items by produceState<List<Place>?>(null, query, index) {
        value = null
        val directory = index ?: return@produceState
        val text = query
        if (text.isNotEmpty()) delay(160)
        value = withContext(Dispatchers.Default) { directory.find(text, origin) }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                PageBar("Найти место", onDismiss)
                OutlinedTextField(query, { query = it.take(100) },
                    Modifier.padding(16.dp).fillMaxWidth(), singleLine = true,
                    label = { Text("Адрес, метро или координаты") })
                if (query.isBlank()) Text("БЫСТРЫЙ ПЕРЕХОД", Modifier.padding(horizontal=18.dp),
                    fontFamily=Oswald, color=MaterialTheme.colorScheme.primary, fontSize=16.sp)
                val results = items
                if (results == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (results.isEmpty()) Text("Совпадений нет. Попробуйте название улицы без номера дома или укажите широту и долготу через запятую.",
                    Modifier.padding(18.dp))
                else LazyColumn {
                    items(results) { place ->
                        Column(Modifier.fillMaxWidth().clickable { onResult(place) }.padding(16.dp)) {
                            Text(place.title, fontFamily=Golos, fontSize=17.sp)
                            Text(place.type + " · " + CityMap.coordinates(place.point).label(),
                                color=MaterialTheme.colorScheme.onSurfaceVariant, fontSize=12.sp)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
