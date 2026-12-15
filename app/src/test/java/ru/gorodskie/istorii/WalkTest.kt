package ru.gorodskie.istorii

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WalkTest {
    // Robolectric doesn't create the bound service when the controller connects.
    @get:Rule(order = 0) val playback = object : ExternalResource() {
        private lateinit var service: ServiceController<PlaybackService>
        override fun before() {
            val app = RuntimeEnvironment.getApplication()
            service = Robolectric.buildService(PlaybackService::class.java).create()
            val binder = service.get().onBind(Intent("androidx.media3.session.MediaSessionService"))
            shadowOf(app).setComponentNameAndServiceForBindService(
                ComponentName(app, PlaybackService::class.java), checkNotNull(binder))
        }
        override fun after() { service.destroy() }
    }

    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    // Optional snapshots of the actual Compose view for layout review.
    private fun capture(name: String, icon: Boolean = false) {
        val directory = System.getenv("WALK_SCREENSHOTS") ?: return
        ui.runOnIdle {
            val view = ui.activity.window.decorView
            val image = if (icon) Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
                else Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            if (icon) {
                val mark = checkNotNull(ui.activity.getDrawable(R.drawable.ic_city))
                mark.setBounds(0, 0, image.width, image.height)
                mark.draw(Canvas(image))
            } else view.draw(Canvas(image))
            File(directory, name + ".png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            image.recycle()
        }
    }

    @Test
    @Config(qualifiers = "w432dp-h768dp-400dpi")
    fun storeListing() {
        awaitMap()
        capture("play-icon", icon = true)
        capture("play-map")
        ui.onNodeWithText("Читать").performClick()
        capture("play-tram")
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithContentDescription("Дворцовая площадь").performClick()
        ui.onNodeWithText("Читать").performClick()
        ui.onNodeWithContentDescription("В избранное").performClick()
        capture("play-column")
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithContentDescription("Список историй").performClick()
        capture("play-walk")
        ui.onNodeWithText("Камень для Медного всадника").performClick()
        ui.onNodeWithText("Слушать").performClick()
        ui.onNodeWithContentDescription("Перемотка").assertIsDisplayed()
        capture("play-player")
        ui.onNodeWithContentDescription("Свернуть плеер").performClick()
        ui.onNodeWithContentDescription("Закрыть плеер").performClick()
        ui.onNodeWithContentDescription("Найти место").performClick()
        ui.waitUntil(20000) {
            ui.onAllNodesWithText("Кронштадт").fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText("Кронштадт").performClick()
        awaitTiles()
        capture("play-kronstadt")
        ui.onNodeWithText("Предложить").performClick()
        awaitTiles()
        capture("play-place")
    }

    private fun awaitMap() {
        ui.waitUntil(15000) {
            ui.onAllNodesWithText("Читать").fetchSemanticsNodes().isNotEmpty()
        }
        ui.waitForIdle()
    }

    private fun awaitTiles() {
        ui.waitUntil(20000) {
            ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
                .fetchSemanticsNodes().isEmpty()
        }
        ui.waitForIdle()
    }

    @Test fun proposeInKronstadtAndReturnToWalk() {
        awaitMap()
        ui.onNodeWithText("Город").performClick()
        awaitTiles()
        capture("city")
        ui.onNodeWithContentDescription("Показать истории прогулки").performClick()
        ui.onNodeWithText("Предложить").performClick()
        ui.onNodeWithContentDescription("Найти место").performClick()
        ui.waitUntil(20000) {
            ui.onAllNodesWithText("Кронштадт").fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText("Кронштадт").performClick()
        awaitTiles()
        capture("kronstadt")
        ui.onNodeWithContentDescription("Приблизить").performClick()
        ui.onNodeWithContentDescription("Приблизить").performClick()
        awaitTiles()
        capture("choose")
        val initial = CityMap.coordinates(Pixel(-85571/8f,-16103/8f)).label()
        ui.onNodeWithText(initial).assertIsDisplayed()
        ui.onNodeWithTag("streetMap").performTouchInput { swipeLeft() }
        awaitTiles()
        val coords = ui.onNodeWithText("59.", substring=true).fetchSemanticsNode()
            .config[SemanticsProperties.Text].single().text
        org.junit.Assert.assertNotEquals(initial,coords)
        org.junit.Assert.assertTrue(coords.contains(", 29."))
        ui.onNodeWithText("Далее").performClick()
        ui.onNodeWithText(coords).assertIsDisplayed()
        ui.onNodeWithText("Название места").performTextInput("Новая точка")
        ui.onNodeWithText("Что здесь произошло?").performTextInput("История Кронштадта")
        ui.onNodeWithText("Скопировать заявку").performScrollTo().performClick()
        val clipboard = ui.activity.getSystemService(android.content.ClipboardManager::class.java)
        val text = clipboard.primaryClip!!.getItemAt(0).text.toString()
        org.junit.Assert.assertTrue(text.contains(coords))
        org.junit.Assert.assertTrue(text.contains("mail@vladische.ru"))
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithContentDescription("Дворцовая площадь").assertIsDisplayed()
    }

    @Test fun walkFromMapToArticleAndFavorites() {
        awaitMap()
        capture("map")
        val stories = OfflineCatalog(ui.activity).load()
        for (story in stories) {
            ui.onNodeWithContentDescription(story.site).assertIsDisplayed()
        }
        ui.onNodeWithContentDescription("Дворцовая площадь").performClick()
        ui.onNodeWithText(stories.first().title, ignoreCase = true).assertIsDisplayed()
        ui.onNodeWithText("Читать").performClick()
        capture("article")
        ui.onNodeWithContentDescription("В избранное").performClick()
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithContentDescription("Список историй").performClick()
        capture("list")
        ui.onNodeWithText("Избранное").performClick()
        ui.onNodeWithText(stories.first().title, ignoreCase = true).assertIsDisplayed()
        ui.onNodeWithText(stories.last().title, ignoreCase = true).assertDoesNotExist()
        ui.onNodeWithContentDescription("Убрать из избранного").performClick()
        ui.onNodeWithText("Нажмите на сердце", substring = true).assertIsDisplayed()
    }

    @Test fun privacyIsReadableOfflineAndBackReturnsToAbout() {
        awaitMap()
        ui.onNodeWithText("СПб").performClick()
        ui.onNodeWithText("Политика конфиденциальности").performClick()
        ui.onNodeWithText("О приложении").assertIsDisplayed()
        capture("privacy")
        ui.onNodeWithText("90 дней после рассмотрения", substring = true)
            .performScrollTo().assertIsDisplayed()
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithText("О прогулке").assertIsDisplayed()
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithText("Читать").assertIsDisplayed()
    }

    @Test fun audioControlsCollapseAndClose() {
        awaitMap()
        ui.onNodeWithText("Слушать").assertIsEnabled().performClick()
        ui.onNodeWithContentDescription("Перемотка").assertIsDisplayed()
        ui.onNodeWithContentDescription("Свернуть плеер").performClick()
        ui.onNodeWithContentDescription("Закрыть плеер").performClick()
        ui.onNodeWithText("От Дворцовой до Исаакиевской").assertIsDisplayed()
    }

    @Test fun suggestPlaceAndReturnToMapWithoutLosingDraft() {
        awaitMap()
        ui.onNodeWithText("Предложить").performClick()
        ui.onNodeWithContentDescription("Выбранное место").assertIsDisplayed()
        ui.onNodeWithText("Далее").performClick()
        ui.onNodeWithText("Открыть почту").assertIsNotEnabled()
        ui.onNodeWithText("Название места").performTextInput("Двор")
        ui.onNodeWithText("Что здесь произошло?").performTextInput("Концерт")
        ui.onNodeWithContentDescription("Назад").performClick()
        ui.onNodeWithText("Далее").performClick()
        ui.onNodeWithText("Двор").assertExists()
        capture("proposal")
        ui.onNodeWithText("Скопировать заявку").assertIsEnabled()
        ui.onNodeWithText("Открыть почту").assertIsEnabled()
    }
}
