package ru.gorodskie.istorii

import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.graphics.PathParser
import kotlin.math.*

class StreetPlan(layers: Map<String, String>) {
    val paths = layers.mapValues { requireNotNull(PathParser.createPathFromPathData(it.value)) }
}

@Stable
class Camera(x: Float = 200f, y: Float = 211f, z: Float = 1f) {
    var centerX by mutableFloatStateOf(x)
        private set
    var centerY by mutableFloatStateOf(y)
        private set
    var zoom by mutableFloatStateOf(z)
        private set

    val center get() = Pixel(centerX, centerY)
    fun reset() = move(Pixel(200f,211f),1f)
    fun city() = move(Pixel(-4030f,0f), MIN_ZOOM)
    fun move(point: Pixel, magnification: Float) {
        centerX = point.x.coerceIn(X)
        centerY = point.y.coerceIn(Y)
        zoom = magnification.coerceIn(MIN_ZOOM,4f)
    }
    fun viewport(w: Float, h: Float): Frame {
        val scale = min(w / 390f, h / 395f) * zoom
        return Frame(scale, w / 2 - centerX * scale, h / 2 - centerY * scale)
    }
    fun change(w: Float, h: Float, focus: Offset, pan: Offset, factor: Float) {
        val at = viewport(w, h).world(focus)
        val next = (zoom * factor).coerceIn(MIN_ZOOM, 4f)
        val scale = min(w / 390f, h / 395f) * next
        move(Pixel(at.x + (w / 2 - focus.x - pan.x) / scale,
                   at.y + (h / 2 - focus.y - pan.y) / scale), next)
    }
    companion object {
        const val MIN_ZOOM = .012f
        // Extent of the RU-SPE extract in our Mercator coordinates.
        private val X = -18413f..10331f
        private val Y = -14358f..14419f
        fun contains(p: Pixel) = p.x in X && p.y in Y
        val saver = listSaver<Camera, Float>(
            save = { listOf(it.centerX, it.centerY, it.zoom) },
            restore = { Camera(it[0], it[1], it[2]) }
        )
    }
}

data class Frame(val scale: Float, val dx: Float, val dy: Float) {
    fun world(offset: Offset) = Pixel((offset.x - dx) / scale, (offset.y - dy) / scale)
    fun screen(pixel: Pixel) = Offset(pixel.x * scale + dx, pixel.y * scale + dy)
}

private data class RoadLabel(val title: String, val x: Float, val y: Float, val rotation: Float)
private val roadNames = listOf(
    RoadLabel("Н Е В А",89f,79f,-36f), RoadLabel("Мойка",121f,431f,-16f),
    RoadLabel("Невский пр.",332f,194f,13f), RoadLabel("Гороховая ул.",294f,299f,53f),
    RoadLabel("Большая Морская",81f,370f,-34f), RoadLabel("Дворцовый мост",182f,18f,53f),
    RoadLabel("Александровский сад",141f,228f,-36f)
)

@Composable
fun WalkingMap(
    modifier: Modifier, data: WalkData, camera: Camera, selected: String?, pickMode: Boolean,
    onSelect: (Story) -> Unit, onPick: (Pixel) -> Unit, onEmpty: () -> Unit, onAdd: () -> Unit
) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val font = remember(ctx) { ctx.resources.getFont(R.font.golos) }
    val land = if (dark) Color(0xFF172B44) else Color(0xFFF1EFE6)
    val color = MaterialTheme.colorScheme.onSurface
    val palette = remember(dark) {
        if (dark) listOf(0xFF21464A,0xFF152239,0xFF103864,0xFF304661,0xFF4B6383,0xFF152239)
        else listOf(0xFFC6D8CF,0xFFFFFDF7,0xFF92B9DE,0xFFD5D4CB,0xFFBDC5C9,0xFFFFFDF7)
    }
    var searching by rememberSaveable { mutableStateOf(false) }
    if (searching) PlaceSearch(camera.center, { searching = false }) {
        camera.move(it.point, it.zoom)
        searching = false
    }
    val empty by rememberUpdatedState(onEmpty)
    val pick by rememberUpdatedState(onPick)
    BoxWithConstraints(modifier.clipToBounds().background(land)) {
        val w = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val h = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val f = camera.viewport(w,h)
        val visible = data.stories.map { it to f.screen(CityMap.pixel(it.point)) }
        val dp = density.density
        val zoomPoint = Offset(w/2,h/2)
        val detailed = !pickMode && camera.zoom == 1f && camera.center == Pixel(200f,211f)
            && f.world(Offset.Zero).let { it.x >= -103 && it.y >= -108 }
            && f.world(Offset(w,h)).let { it.x <= 493 && it.y <= 501 }
        val window = if (detailed) null else Window.visible(f,w,h,camera.zoom)
        var tiles by remember { mutableStateOf(emptyList<TileContent>()) }
        var loaded by remember { mutableStateOf<Window?>(null) }
        LaunchedEffect(window) {
            if (window != null) {
                tiles = withContext(Dispatchers.IO) { data.atlas.load(window) }
                loaded = window
            }
        }
        val controls = RectF(w - 61*dp, h - 172*dp, w, h - 20*dp)
        val suggest = RectF(0f, 0f, min(176*dp,w-62*dp),66*dp)
        val blocked = mutableListOf(controls, suggest, RectF(w-118*dp,0f,w,68*dp))
        if (pickMode) blocked.add(RectF(w/2-19*dp,h/2-19*dp,w/2+19*dp,h/2+19*dp))
        val cluster = !pickMode && camera.zoom < .76f
        val group = f.screen(Pixel(200f,211f))
        if (cluster) blocked.add(RectF(group.x-24*dp,group.y-24*dp,group.x+24*dp,group.y+24*dp))
        val markers = if (cluster || pickMode) emptyList() else visible.filter { (_,p) ->
            p.x in 18*dp..w-18*dp && p.y in 40*dp..h-4*dp &&
                blocked.none { RectF.intersects(it, RectF(p.x-21*dp,p.y-48*dp,p.x+21*dp,p.y)) }
        }
        Box(Modifier.fillMaxSize().testTag("streetMap")
            .pointerInput(camera, w,h) {
                detectTransformGestures { centroid,pan,zoom,_ ->
                    camera.change(w,h,centroid,pan,zoom)
                }
            }
            .pointerInput(camera,w,h,pickMode) {
                fun mark(p: Offset) {
                    val pixel = camera.viewport(w,h).world(p)
                    if (Camera.contains(pixel)) {
                        if (pickMode) camera.move(pixel,camera.zoom) else pick(pixel)
                    }
                }
                detectTapGestures(
                    onTap = { if(pickMode) mark(it) else empty() },
                    onLongPress = { mark(it) },
                    onDoubleTap = { camera.change(w,h,it,Offset.Zero,2f) }
                )
            }
            .drawWithCache {
                val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                }
                val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = font; textAlign = Paint.Align.CENTER
                }
                val occupied = blocked.toMutableList()
                occupied.add(RectF(0f, h-33*dp, 111*dp, h))
                for ((_,p) in markers) occupied.add(RectF(p.x-23*dp,p.y-52*dp,p.x+23*dp,p.y+5*dp))
                fun fits(box: RectF) = box.left>2*dp && box.right<w-2*dp && box.top>0 &&
                    box.bottom<h-16*dp && occupied.none { RectF.intersects(box,it) }
                val captions = mutableListOf<Pair<List<String>, RectF>>()
                label.textSize = 12.5f*dp; label.isFakeBoldText = true
                if (!pickMode) for ((s,p) in markers) {
                    val lines=s.tag.lines()
                    val bw=lines.maxOf { label.measureText(it) }
                    val bh=lines.size*15*dp
                    val top=p.y-24*dp-bh/2
                    val box = listOf(p.x+28*dp,p.x-28*dp-bw).map { RectF(it,top,it+bw,top+bh) }
                        .firstOrNull { fits(it) } ?: continue
                    captions.add(lines to box)
                    occupied.add(box)
                }
                val cityNames = if (detailed) emptyList() else
                    atlasLabels(tiles,f,camera.zoom,dp,w,h,occupied,label)
                val roads = if (!detailed) emptyList() else roadNames.mapNotNull { road ->
                    val p = f.screen(Pixel(road.x,road.y))
                    label.isFakeBoldText = false
                    label.textSize = if(road.title=="Н Е В А") 14*dp else 11*dp
                    val half = label.measureText(road.title) / 2
                    val angle = Math.toRadians(road.rotation.toDouble())
                    val dx = cos(angle).toFloat()
                    val dy = sin(angle).toFloat()
                    // Check the whole rotated caption, including its ends near controls.
                    val sections = ceil(half / (4*dp)).toInt().coerceAtLeast(1)
                    for (i in 0..sections) {
                        val offset = half * (2f * i / sections - 1f)
                        val x = p.x + offset * dx + 4*dp * dy
                        val y = p.y + offset * dy - 4*dp * dx
                        if (!fits(RectF(x-7*dp,y-7*dp,x+7*dp,y+7*dp))) return@mapNotNull null
                    }
                    road to p
                }
                onDrawBehind {
                    drawIntoCanvas { canvas ->
                        val c=canvas.nativeCanvas
                        c.save()
                        c.translate(f.dx,f.dy);c.scale(f.scale,f.scale)
                        fun path(key: String, index: Int, line: Float = 0f) {
                            brush.color=palette[index].toInt()
                            brush.style=if(line==0f) Paint.Style.FILL else Paint.Style.STROKE
                            brush.strokeWidth=line
                            c.drawPath(data.streets.paths.getValue(key),brush)
                        }
                        if (detailed) {
                            path("park",0);path("square",1);path("water",2);path("buildings",3);path("monument",4)
                            path("walk",5,1.5f);path("street",5,4f);path("main",5,5.5f)
                        } else drawAtlas(c,tiles,brush,dark,f.scale,dp)
                        c.restore()
                        fun outlined(text: String, x: Float, y: Float, ink: Int) {
                            label.style=Paint.Style.STROKE;label.strokeWidth=2.6f*dp
                            label.color=land.toArgb(); c.drawText(text,x,y,label)
                            label.style=Paint.Style.FILL;label.color=ink;c.drawText(text,x,y,label)
                        }
                        for (name in cityNames) {
                            c.save()
                            c.translate(name.at.x,name.at.y)
                            c.rotate(name.angle)
                            label.textSize=name.size
                            label.isFakeBoldText=name.bold
                            val tint=if (name.bold) color.toArgb() else if(dark) 0xFFC1D9EF.toInt() else 0xFF395671.toInt()
                            outlined(name.name,0f,name.size*.34f,tint)
                            c.restore()
                        }
                        for ((road,p) in roads) {
                            c.save();c.rotate(road.rotation,p.x,p.y)
                            label.isFakeBoldText = false
                            label.textSize = if(road.title=="Н Е В А") 14*dp else 11*dp
                            val tint=if(dark) 0xFFC1D9EF.toInt() else 0xFF395671.toInt()
                            outlined(road.title,p.x,p.y,tint)
                            c.restore()
                        }
                        label.textSize=12.5f*dp;label.isFakeBoldText=true
                        for ((lines,box) in captions) lines.forEachIndexed { i,text ->
                            outlined(text,box.centerX(),box.top+(12+15*i)*dp,color.toArgb())
                        }
                    }
                }
            })
        if (!pickMode) for ((story,p) in markers) key(story.id) {
            StreetPin(story.number,story.site,story.id==selected,p) { onSelect(story) }
        }
        if (cluster && group.x in 0f..w && group.y in 0f..h) {
            Box(Modifier.offset { IntOffset((group.x-24*dp).roundToInt(),(group.y-24*dp).roundToInt()) }
                .size(48.dp).background(Enamel,Corner).border(2.dp,Paper,Corner)
                .semantics { contentDescription = "Показать истории прогулки" }
                .clickable { camera.reset() }, contentAlignment=Alignment.Center) {
                Text(data.stories.size.toString(),color=Paper,fontFamily=Oswald,fontSize=20.sp)
            }
        }
        if (pickMode) {
            Canvas(Modifier.align(Alignment.Center).size(38.dp).semantics {
                contentDescription = "Выбранное место"
            }) {
                drawCircle(Paper,15.dp.toPx(),style=Stroke(5.dp.toPx()))
                drawCircle(Iron,15.dp.toPx(),style=Stroke(3.dp.toPx()))
                drawCircle(Signal,14.dp.toPx(),style=Stroke(2.dp.toPx()))
                drawCircle(Iron,4.dp.toPx())
                drawCircle(Signal,2.6.dp.toPx())
            }
        }
        if (window != null && window != loaded)
            LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.BottomCenter))
        if (window != null && window == loaded && tiles.isEmpty())
            Text("За пределами схемы", Modifier.align(Alignment.TopCenter).padding(top=76.dp)
                .background(MaterialTheme.colorScheme.surface).padding(6.dp),fontSize=13.sp)
        Surface(Modifier.align(Alignment.TopEnd).padding(end=10.dp,top=12.dp),
            color=MaterialTheme.colorScheme.surface,shape=Corner,shadowElevation=2.dp) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick=camera::city,contentPadding=PaddingValues(horizontal=8.dp)) {
                    Text("Город",fontSize=14.sp)
                }
                IconButton(onClick={searching=true}) {
                    Icon(Icons.Default.Search, "Найти место",tint=MaterialTheme.colorScheme.primary)
                }
            }
        }
        Surface(Modifier.align(Alignment.BottomEnd).padding(end=10.dp,bottom=25.dp),
            color=MaterialTheme.colorScheme.surface,shape=Corner,shadowElevation=2.dp) {
            Column {
                IconButton(onClick={ camera.change(w,h,zoomPoint,Offset.Zero,2f) },enabled=camera.zoom<4) {
                    Icon(Icons.Default.Add,"Приблизить")
                }
                HorizontalDivider(Modifier.width(48.dp))
                IconButton(onClick={ camera.change(w,h,Offset(w/2,h/2),Offset.Zero,.5f) },
                    enabled=camera.zoom>Camera.MIN_ZOOM,modifier=Modifier.semantics {contentDescription="Отдалить"}) {
                    Text("−",fontSize=24.sp)
                }
                if (camera.zoom!=1f || camera.centerX!=200f || camera.centerY!=211f) {
                    HorizontalDivider(Modifier.width(48.dp))
                    TextButton(onClick=camera::reset,contentPadding=PaddingValues(0.dp),modifier=Modifier.width(48.dp)) {
                        Text("Все", fontSize=13.sp)
                    }
                }
            }
        }
        if (!pickMode) Surface(Modifier.align(Alignment.TopStart).padding(start=12.dp,top=12.dp),
            color=MaterialTheme.colorScheme.surface,shape=Corner,shadowElevation=2.dp) {
            TextButton(onClick=onAdd,shape=Corner,contentPadding=PaddingValues(horizontal=11.dp)) {
                Icon(Icons.Default.Add,null,Modifier.size(18.dp))
                Spacer(Modifier.width(5.dp))
                Text("Предложить",fontSize=14.sp)
            }
        }
        if (maxWidth >= 280.dp && maxHeight >= 190.dp) {
            val mPerDp = CityMap.metersPerUnit(f.world(Offset(w/2,h/2))) * dp / f.scale
            val meters = listOf(50000,20000,10000,5000,2000,1000,500,200,100,50,20,10).firstOrNull { it <= 92 * mPerDp } ?: 10
            val span = (meters / mPerDp).dp
            Box(Modifier.align(Alignment.BottomStart).padding(start=12.dp,bottom=8.dp)
                .background(land.copy(alpha=0.86f)).width(span).drawBehind {
                    val stroke = 1.dp.toPx()
                    val y = size.height - stroke
                    for (x in listOf(0f, size.width))
                        drawLine(color, Offset(x,y-6.dp.toPx()), Offset(x,y), stroke)
                    drawLine(color, Offset(0f,y),Offset(size.width,y),stroke)
                }, contentAlignment = Alignment.Center) {
                Text(if (meters>=1000) (meters/1000).toString()+" км" else meters.toString()+" м",
                    fontSize=11.sp, lineHeight=16.sp)
            }
        }
        Text("© Участники OpenStreetMap", color=MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize=11.sp, lineHeight=16.sp,
            modifier=Modifier.align(Alignment.BottomEnd).background(MaterialTheme.colorScheme.surface)
                .clickable { openWeb(ctx,"https://www.openstreetmap.org/copyright?locale=ru") }
                .padding(horizontal=6.dp,vertical=1.dp))
    }
}

@Composable
private fun StreetPin(number: String, place: String, active: Boolean, pos: Offset, onTap: () -> Unit) {
    val raise by animateDpAsState(if(active) 4.dp else 0.dp,tween(155),label="Подъём метки")
    val echo = remember { Animatable(1f) }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (initialized && active) {
            echo.snapTo(0f);echo.animateTo(1f,tween(290))
        }
        initialized = true
    }
    val bg=if(active) Signal else Enamel
    val fg=if(active) Iron else Paper
    Box(Modifier.offset { IntOffset(pos.x.roundToInt()-24.dp.roundToPx(),pos.y.roundToInt()-48.dp.roundToPx()) }
        .size(48.dp).semantics { contentDescription=place; selected=active }
        .clickable(role=Role.Button, onClick=onTap),contentAlignment=Alignment.Center) {
        Box(Modifier.offset(y=-raise).size(39.dp,35.dp).drawBehind {
            val v=echo.value
            if (active && v<1f) {
                val a=(12.dp*v).toPx()
                drawRoundRect(fg.copy(alpha=(1f-v)*.8f), Offset(-a,-a),
                    Size(size.width+2*a,size.height+2*a),style=Stroke(1.6.dp.toPx()))
            }
            val triangle=Path().apply {
                moveTo(center.x-6.dp.toPx(),size.height-1)
                lineTo(center.x,size.height+7.dp.toPx())
                lineTo(center.x+6.dp.toPx(),size.height-1);close()
            }
            drawPath(triangle,if(active) Iron else Enamel)
            if (active) drawCircle(Iron,3.dp.toPx(),Offset(center.x,size.height+11.dp.toPx()))
        }.background(bg,Corner).border(1.dp,fg,Corner).padding(3.dp)
            .border(1.dp,fg,RoundedCornerShape(2.dp)),contentAlignment=Alignment.Center) {
            Text(number,fontFamily=Oswald,fontSize=18.dp.let { with(LocalDensity.current){it.toSp()} },
                lineHeight=20.sp,fontWeight=FontWeight.Medium,color=fg)
        }
    }
}
