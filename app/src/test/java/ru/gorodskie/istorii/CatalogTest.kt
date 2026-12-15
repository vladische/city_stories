package ru.gorodskie.istorii

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CatalogTest {
    @Test fun offlineAtlasReachesOuterDistrictsAndKeepsCoordinates() = runBlocking {
        val assets = RuntimeEnvironment.getApplication().assets
        val atlas = CityAtlas(assets)
        val directory = PlaceIndex(assets)
        val camera = Camera()
        val center = camera.center
        camera.city()
        val city = camera.viewport(720f,1000f)
        val full = atlas.load(Window.visible(city,720f,1000f,camera.zoom))
        assertTrue(full.any { it.paths[1] != null })
        for (town in listOf("Кронштадт","Пушкин","Зеленогорск","Колпино","Петергоф")) {
            val place = directory.find(town,center).first { it.title == town && it.kind == 20 }
            val screen = city.screen(place.point)
            assertTrue(town, screen.x in 0f..720f && screen.y in 0f..1000f)
            camera.move(city.world(screen),2f)
            val frame = camera.viewport(720f,1000f)
            assertEquals(place.point.x,camera.centerX,.02f)
            assertEquals(place.point.y,camera.centerY,.02f)
            val data = atlas.load(Window.visible(frame,720f,1000f,camera.zoom))
            assertTrue(town, data.any { it.paths[3] != null })
            assertTrue(town, data.any { (5..9).any { k -> it.paths[k]!=null } })
            val geo = CityMap.coordinates(camera.center)
            assertEquals(geo.label(), CityMap.coordinates(CityMap.pixel(geo)).label())
        }
    }

    @Test fun searchAddressesMetroAndCoordinatesOffline() = runBlocking {
        val directory = PlaceIndex(RuntimeEnvironment.getApplication().assets)
        val origin = Camera().center
        val house = directory.find("Невский 28",origin).first { it.title == "Невский проспект 28" }
        assertEquals(25,house.kind)
        assertEquals(23,directory.find("метро Купчино",origin).first().kind)
        val target = directory.find("59.72342, 30.40473",origin).single()
        val point = CityMap.coordinates(target.point)
        assertEquals(59.72342,point.latitude,.000001)
        assertEquals(30.40473,point.longitude,.000001)
        assertTrue(directory.find("51.500, 30.04",origin).isEmpty())
    }

    @Test fun cameraZoomStaysOnTheTappedPointAndResetRestoresAllMarkers() {
        val camera = Camera()
        val w = 720f
        val h = 912f
        val focus = androidx.compose.ui.geometry.Offset(350f, 290f)
        val start = camera.viewport(w, h)
        val target = start.world(focus)
        camera.change(w, h, focus, androidx.compose.ui.geometry.Offset.Zero, 1.5f)
        val after = camera.viewport(w, h).screen(target)
        assertEquals(focus.x, after.x, 0.001f)
        assertEquals(focus.y, after.y, 0.001f)
        camera.change(w, h, focus, androidx.compose.ui.geometry.Offset.Zero, 10f)
        assertEquals(4f, camera.zoom, 0f)
        camera.reset()
        assertEquals(start, camera.viewport(w, h))
    }

    @Test fun draftAddressAndTextAreSeparateFromTheUserInput() {
        val recipient = RuntimeEnvironment.getApplication().getString(R.string.editor_email)
        val body = "Дворцовая площадь\n&cc=another@example.org + 50% #1"
        val draft = mailIntent(recipient, "Место & источник", body)
        assertEquals(android.content.Intent.ACTION_SENDTO, draft.action)
        assertEquals("mailto", draft.scheme)
        assertEquals(recipient, draft.dataString!!.substringAfter(":").substringBefore("?"))
        assertFalse(draft.dataString!!.contains("&cc="))
        assertEquals(body, android.net.Uri.decode(draft.dataString!!.substringAfter("&body=")))
    }

    @Test fun bundledWalkIsComplete() {
        val context = RuntimeEnvironment.getApplication()
        val catalog = OfflineCatalog(context)
        val stories = catalog.load()
        assertEquals(5, stories.map { it.id }.distinct().size)
        assertEquals(8, catalog.mapLayers().size)
        val coords = org.json.JSONObject(context.assets.open("map.json").bufferedReader().use { it.readText() }).getJSONArray("pins")
        stories.forEachIndexed { index, story ->
            val p = CityMap.pixel(story.point)
            assertEquals(coords.getJSONArray(index).getDouble(0), p.x.toDouble(), 0.1)
            assertEquals(coords.getJSONArray(index).getDouble(1), p.y.toDouble(), 0.1)
            val roundtrip = CityMap.coordinates(p)
            assertEquals(story.point.latitude, roundtrip.latitude, 0.000001)
            assertEquals(story.point.longitude, roundtrip.longitude, 0.000001)
            assertTrue(story.url.startsWith("https://"))
            assertTrue(story.paragraphs.size >= 3)
            for (file in listOf(story.audio, story.poster)) {
                context.resources.openRawResource(file).use { assertTrue(it.available() > 10000) }
            }
        }
        assertEquals("mail@vladische.ru", context.getString(R.string.editor_email))
    }
}
