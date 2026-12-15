package ru.gorodskie.istorii

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import android.app.Application
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val Enamel = Color(0xFF1646AC)
val Signal = Color(0xFFFF632B)
val Iron = Color(0xFF0C1C32)
val Paper = Color(0xFFF6F4ED)
val Oswald = FontFamily(Font(R.font.oswald, FontWeight.Medium))
val Golos = FontFamily(Font(R.font.golos))
val Corner = RoundedCornerShape(4.dp)

@Composable
fun CityTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFF97BBFF), surface = Iron, onSurface = Paper,
        secondaryContainer = Enamel, onSecondaryContainer = Paper,
        onSurfaceVariant = Color(0xFFAEC0D6), background = Iron, onBackground = Paper,
        outlineVariant = Color(0xFF415470)
    ) else lightColorScheme(
        primary = Enamel, surface = Paper, onSurface = Iron, background = Paper, onBackground = Iron,
        secondaryContainer = Enamel, onSecondaryContainer = Paper,
        onSurfaceVariant = Color(0xFF53637A), outlineVariant = Color(0xFFCFD1CE)
    )
    MaterialTheme(colorScheme = colors) {
        ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = Golos)) { content() }
    }
}

data class WalkData(val stories: List<Story>, val streets: StreetPlan, val atlas: CityAtlas)

class WalkViewModel(app: Application) : AndroidViewModel(app) {
    var draftTitle by mutableStateOf("")
    var draftNote by mutableStateOf("")
    var draftSource by mutableStateOf("")
    var data by mutableStateOf<WalkData?>(null)
        private set
    var error by mutableStateOf(false)
        private set
    private val saved = app.getSharedPreferences("walk", 0)
    var favorites by mutableStateOf(saved.getStringSet("favorites", emptySet()).orEmpty().toSet())
        private set

    init {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val catalog = OfflineCatalog(app)
                    WalkData(catalog.load(), StreetPlan(catalog.mapLayers()), CityAtlas(app.assets))
                }
            }.onSuccess { data = it }.onFailure { error = true }
        }
    }

    fun bookmark(story: Story) {
        favorites = if (story.id in favorites) favorites - story.id else favorites + story.id
        saved.edit().putStringSet("favorites", favorites).apply()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CityTheme { CityApp() } }
    }
}

@Composable
fun CityApp(model: WalkViewModel = viewModel()) {
    val content = model.data
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.fillMaxWidth().background(Enamel).windowInsetsTopHeight(WindowInsets.statusBars))
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(
                WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
            ))) {
                when {
                    content != null -> Walk(content, model)
                    model.error -> Text("Не удалось открыть прогулку. Проверьте установку приложения.", Modifier.padding(24.dp))
                    else -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
            }
        }
    }
}

enum class Screen { MAP, LIST, READ, PICK, PROPOSE, ABOUT, PRIVACY }
enum class Deck { OVERVIEW, STORY, AUDIO, MINI }

@Composable
private fun Walk(data: WalkData, model: WalkViewModel) {
    val audio = rememberNarration(LocalContext.current)
    val stories = data.stories
    var screen by rememberSaveable { mutableStateOf(Screen.MAP) }
    var selected by rememberSaveable { mutableStateOf("tram") }
    val story = stories.firstOrNull { it.id == selected } ?: stories.first()
    var deck by rememberSaveable { mutableStateOf(Deck.STORY) }
    var filterSaved by rememberSaveable { mutableStateOf(false) }
    val map = rememberSaveable(saver = Camera.saver) { Camera() }
    val picker = rememberSaveable(saver = Camera.saver) { Camera() }
    fun propose(at: Pixel) {
        picker.move(at, map.zoom)
        screen = Screen.PICK
    }

    fun select(next: Story) {
        if (next.id != story.id) {
            audio.pause()
            selected = next.id
            deck = Deck.STORY
        } else deck = if (audio.storyId == selected) Deck.AUDIO else Deck.STORY
        if (screen == Screen.LIST) map.reset()
        screen = Screen.MAP
    }
    fun closeDeck() {
        when (deck) {
            Deck.AUDIO -> deck = Deck.MINI
            else -> { audio.pause(); deck = Deck.OVERVIEW }
        }
    }
    fun back() {
        when (screen) {
            Screen.MAP -> closeDeck()
            Screen.PROPOSE -> screen = Screen.PICK
            Screen.PRIVACY -> screen = Screen.ABOUT
            else -> screen = Screen.MAP
        }
    }
    BackHandler(screen != Screen.MAP || deck == Deck.STORY || deck == Deck.AUDIO) { back() }
    LaunchedEffect(audio.storyId) {
        val current = audio.storyId
        if (current != null && current != selected && audio.playing) {
            selected = current
            deck = Deck.MINI
        }
    }
    val next = stories[(stories.indexOf(story) + 1) % stories.size]
    Column(Modifier.fillMaxSize()) {
        when (screen) {
            Screen.MAP, Screen.PICK -> {
                val picking = screen == Screen.PICK
                if (picking) PageBar("Укажите место", ::back) else
                    StreetSign({ screen = Screen.LIST }, { screen = Screen.ABOUT })
                val bottom: @Composable () -> Unit = {
                    if (picking) PickActions(
                        CityMap.coordinates(picker.center),
                        onAccept = { screen = Screen.PROPOSE }
                    ) else StoryDeck(
                        story, deck, audio, onClose = ::closeDeck,
                        onRead = { screen = Screen.READ },
                        onListen = { deck = Deck.AUDIO; audio.play(story) },
                        onExpand = { deck = Deck.AUDIO },
                        onNext = { map.reset(); select(next); audio.play(next); deck = Deck.AUDIO },
                        onList = { screen = Screen.LIST }
                    )
                }
                val chart: @Composable (Modifier) -> Unit = { box ->
                    WalkingMap(
                        box, data, if (picking) picker else map, if (deck == Deck.OVERVIEW) null else selected,
                        picking, ::select, onPick = ::propose,
                        onEmpty = { if (!picking && deck != Deck.MINI) closeDeck() },
                        onAdd = { propose(map.center) }
                    )
                }
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    if (maxWidth > maxHeight && maxWidth >= 580.dp) {
                        Row { chart(Modifier.weight(1f).fillMaxHeight())
                            Column(Modifier.width(273.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 12.dp)) { bottom() }
                        }
                    } else Column {
                        chart(Modifier.fillMaxWidth().weight(1f))
                        bottom()
                    }
                }
            }
            Screen.LIST -> StoryList(stories, model, filterSaved, { filterSaved = it }, ::select, ::back)
            Screen.READ -> Article(story, model, audio, ::back, { select(next); screen = Screen.READ })
            Screen.PROPOSE -> Suggestion(CityMap.coordinates(picker.center), model, ::back)
            Screen.ABOUT -> About(::back) { screen = Screen.PRIVACY }
            Screen.PRIVACY -> PrivacyPolicy(::back)
        }
    }
}

@Composable
fun StreetSign(onList: () -> Unit, onAbout: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Enamel).padding(5.dp)
        .border(1.5.dp, Paper, Corner).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onList) { Icon(Icons.AutoMirrored.Filled.List, "Список историй", tint = Paper) }
        Text(stringResource(R.string.app_name).uppercase(), Modifier.weight(1f),
            color = Paper, fontFamily = Oswald, fontWeight = FontWeight.Medium,
            fontSize = 21.sp, letterSpacing = 0.6.sp, lineHeight = 24.sp)
        VerticalDivider(Modifier.height(46.dp), color = Paper)
        TextButton(onClick = onAbout, contentPadding = PaddingValues(horizontal = 10.dp)) {
            Text("СПб", color = Paper, fontFamily = Oswald, fontSize = 18.sp)
        }
    }
}

@Composable
fun PageBar(title: String, onBack: () -> Unit, action: @Composable () -> Unit = {}) {
    CompositionLocalProvider(LocalContentColor provides Paper) {
        Row(Modifier.fillMaxWidth().background(Enamel).padding(vertical = 3.dp, horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
            Text(title, Modifier.weight(1f), fontFamily = Oswald, fontSize = 21.sp, lineHeight = 26.sp)
            action()
        }
    }
}
