package ru.gorodskie.istorii

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.util.Locale
import kotlin.math.*

private fun time(ms: Long): String = String.format(Locale.ROOT,"%d:%02d", ms / 60000,ms / 1000 % 60)

@Composable
fun SignalButton(caption: String, onTap: () -> Unit, modifier: Modifier = Modifier,
                 enabled: Boolean = true, play: Boolean = false) {
    Button(onClick=onTap, enabled=enabled,shape=Corner,
        modifier=modifier.heightIn(min=48.dp), contentPadding=PaddingValues(horizontal=12.dp, vertical=8.dp),
        colors=ButtonDefaults.buttonColors(containerColor=Signal,contentColor=Iron)) {
        if (play) { Icon(Icons.Filled.PlayArrow,null,Modifier.size(20.dp)); Spacer(Modifier.width(5.dp)) }
        Text(caption,fontFamily=Golos,fontWeight=FontWeight.SemiBold,fontSize=15.sp)
    }
}

@Composable
private fun StoryMeta(story: Story, modifier: Modifier) {
    Row(modifier,verticalAlignment=Alignment.CenterVertically) {
        Image(painterResource(story.poster),null,Modifier.size(84.dp,66.dp).clip(Corner),contentScale=ContentScale.Crop)
        Spacer(Modifier.width(13.dp))
        Column {
            Text(story.number+"   /   "+story.year+" ГОД",color=MaterialTheme.colorScheme.primary,
                fontFamily=Golos,fontSize=12.sp,lineHeight=16.sp,letterSpacing=0.6.sp,fontWeight=FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(story.title,fontFamily=Oswald,fontSize=22.sp,lineHeight=25.sp,
                fontWeight=FontWeight.Medium,maxLines=3,overflow=TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TogglePlay(story: Story, audio: Narration) {
    val playing = audio.playing && audio.storyId == story.id
    FilledIconButton(onClick={audio.toggle(story)},shape=Corner,modifier=Modifier.size(48.dp),
        enabled=audio.ready,colors=IconButtonDefaults.filledIconButtonColors(containerColor=Signal,contentColor=Iron)) {
        if (playing) Row(Modifier.semantics { contentDescription="Пауза" },horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            repeat(2) { Box(Modifier.size(5.dp,18.dp).background(Iron)) }
        } else Icon(Icons.Default.PlayArrow,"Воспроизвести")
    }
}

@Composable
private fun Transport(story: Story,audio: Narration, onNext: (() -> Unit)? = null) {
    val current = audio.storyId == story.id
    var drag by remember(story.id) { mutableStateOf<Float?>(null) }
    val total = if(current) audio.duration else 0L
    val position = drag?.toLong() ?: if(current) audio.progress else 0L
    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
        TogglePlay(story,audio)
        Column(Modifier.weight(1f).padding(horizontal=10.dp)) {
            Slider(value=position.toFloat().coerceIn(0f,max(1f,total.toFloat())),onValueChange={drag=it},
                onValueChangeFinished={drag?.let {audio.seek(it.toLong())}; drag=null},
                enabled=total>0,valueRange=0f..max(1f,total.toFloat()),
                modifier=Modifier.height(38.dp).semantics {contentDescription="Перемотка"})
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                Text(time(position),fontSize=12.sp,lineHeight=14.sp)
                Text(time(total),fontSize=12.sp,lineHeight=14.sp)
            }
        }
        if(onNext!=null) IconButton(onClick=onNext) { Icon(Icons.AutoMirrored.Filled.ArrowForward,"Следующая история") }
    }
    if(audio.failure) Text("Запись недоступна. Откройте текст истории.",color=MaterialTheme.colorScheme.error)
}

@Composable
fun StoryDeck(
    story: Story, mode: Deck, audio: Narration, onClose: ()->Unit, onRead: ()->Unit,
    onListen: ()->Unit, onExpand: ()->Unit, onNext: ()->Unit, onList: ()->Unit
) {
    HorizontalDivider()
    Column(Modifier.fillMaxWidth().padding(horizontal=15.dp,vertical=13.dp)) {
        when (mode) {
            Deck.OVERVIEW -> Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ПЕТЕРБУРГ   /   5 ИСТОРИЙ",fontSize=12.sp,color=MaterialTheme.colorScheme.primary)
                    Text("От Дворцовой до Исаакиевской",fontFamily=Oswald,fontSize=24.sp,lineHeight=29.sp)
                }
                TextButton(onClick=onList){Text("Список")}
            }
            Deck.MINI -> Row(verticalAlignment=Alignment.CenterVertically) {
                TogglePlay(story,audio)
                Column(Modifier.weight(1f).clickable(onClick=onExpand).padding(horizontal=12.dp)) {
                    Text(story.number+"  ·  "+time(audio.progress)+" / "+time(audio.duration),color=MaterialTheme.colorScheme.primary,fontSize=12.sp)
                    Text(story.title,fontWeight=FontWeight.SemiBold,fontSize=14.sp)
                }
                IconButton(onClick=onClose){Icon(Icons.Filled.Close,"Закрыть плеер")}
            }
            else -> {
                Row(verticalAlignment=Alignment.Top) {
                    AnimatedContent(targetState=story,modifier=Modifier.weight(1f),label="Смена истории",
                        transitionSpec={
                            (slideInVertically(tween(180)){ it/8 } + fadeIn(tween(150))) togetherWith fadeOut(tween(75))
                        }) { entry ->
                        StoryMeta(entry,Modifier.fillMaxWidth().clickable(onClick=onRead))
                    }
                    IconButton(onClick=onClose){
                        if(mode==Deck.AUDIO) Icon(Icons.Default.KeyboardArrowDown,"Свернуть плеер")
                        else Icon(Icons.Default.Close,"Закрыть карточку")
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (mode == Deck.AUDIO) Transport(story,audio,onNext)
                else {
                    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick=onRead,modifier=Modifier.weight(1f).heightIn(min=48.dp),
                            contentPadding=PaddingValues(8.dp),shape=Corner) {
                            Text("Читать",color=MaterialTheme.colorScheme.onSurface,fontFamily=Golos,fontSize=15.sp)
                        }
                        SignalButton("Слушать",onListen,Modifier.weight(1.16f),enabled=audio.ready,play=true)
                    }
                    if(audio.failure) Text("Ошибка плеера. Статью можно прочитать.",fontSize=13.sp)
                }
            }
        }
    }
}

@Composable
private fun Bookmark(story: Story,model: WalkViewModel) {
    val saved = story.id in model.favorites
    IconToggleButton(checked=saved,onCheckedChange={model.bookmark(story)}) {
        Icon(if(saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            if(saved) "Убрать из избранного" else "В избранное",tint=if(saved) Signal else LocalContentColor.current)
    }
}

@Composable
fun StoryList(stories: List<Story>,model: WalkViewModel, savedOnly: Boolean, onFilter:(Boolean)->Unit,
              onSelect:(Story)->Unit, onBack:()->Unit) {
    PageBar("Истории прогулки",onBack)
    Row(Modifier.padding(horizontal=16.dp,vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        FilterChip(!savedOnly,{onFilter(false)},{Text("Все")},shape=Corner)
        FilterChip(savedOnly,{onFilter(true)},{Text("Избранное")},shape=Corner)
    }
    val items = if(savedOnly) stories.filter { it.id in model.favorites } else stories
    if(items.isEmpty()) Text("Нажмите на сердце рядом с историей, чтобы вернуться к ней позже.",Modifier.padding(20.dp))
    LazyColumn {
        items(items,key={it.id}) { entry ->
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().clickable{ onSelect(entry) }.padding(start=15.dp,end=6.dp,top=15.dp,bottom=15.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    StoryMeta(entry,Modifier.fillMaxWidth())
                    Text(entry.site,Modifier.padding(top=6.dp),fontSize=14.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Bookmark(entry,model)
            }
        }
    }
}

@Composable
fun Article(story: Story,model: WalkViewModel,audio: Narration,back:()->Unit,next:()->Unit) {
    val context=LocalContext.current
    val email=stringResource(R.string.editor_email)
    PageBar(story.site,back){Bookmark(story,model)}
    key(story.id) {
        LazyColumn(contentPadding=PaddingValues(bottom=32.dp)) {
            item {
                Image(painterResource(story.poster),story.site,Modifier.fillMaxWidth().aspectRatio(720f/418f),contentScale=ContentScale.Fit)
                Column(Modifier.padding(horizontal=20.dp,vertical=16.dp)) {
                    Text(story.number+"   /   "+story.year, color=MaterialTheme.colorScheme.primary,
                        fontSize=15.sp,fontWeight=FontWeight.SemiBold)
                    Text(story.title.uppercase(),Modifier.padding(vertical=10.dp),fontFamily=Oswald,
                        fontWeight=FontWeight.Medium,fontSize=32.sp,lineHeight=38.sp)
                    if (audio.storyId == story.id) Transport(story, audio) else
                        SignalButton("Слушать",{audio.play(story)},Modifier.fillMaxWidth(),audio.ready,true)
                }
            }
            items(story.paragraphs){ paragraph ->
                Text(paragraph,Modifier.padding(start=20.dp,end=20.dp,bottom=14.dp),
                    fontFamily=Golos,fontSize=17.sp,lineHeight=26.sp)
            }
            item {
                Column(Modifier.padding(horizontal=20.dp)) {
                    HorizontalDivider()
                    WebLink("Источник · "+story.source,story.url)
                    if(story.id=="tram") WebLink("О памятном участке рельсов","https://petersburglike.ru/2016-06-15/pamyatnik-pervoj-tramvajnoj-linii-2/")
                    if(story.id=="horse") WebLink("О скульптуре и её названии","https://www.gov.spb.ru/press/governor/243666/")
                    if(story.id=="nikolai") WebLink("Об открытии памятника","https://www.gov.spb.ru/press/governor/241352/")
                    WebLink("Фотография места · Wikimedia Commons",story.photoPage)
                    Text(story.credit,fontSize=13.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    if(story.licenseUrl.isNotEmpty()) WebLink(story.license,story.licenseUrl)
                    else Text(story.license,fontSize=13.sp)
                    Spacer(Modifier.height(16.dp))
                    SignalButton("К следующей истории",next,Modifier.fillMaxWidth())
                    TextButton(onClick={
                        composeMail(context,email,"Уточнение к статье «"+story.title+"»",
                            "История "+story.number+" — "+story.title+" ("+story.year+").\nЧто нужно уточнить?\n")
                    }) {Text("Сообщить об ошибке")}
                }
            }
        }
    }
}
