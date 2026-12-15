package ru.gorodskie.istorii

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import kotlin.math.*

private val day = intArrayOf(0xC6D8CF,0x92B9DE,0xE2E0D7,0xD5D4CB)
private val night = intArrayOf(0x21464A,0x103864,0x203552,0x304661)

fun drawAtlas(canvas: Canvas, tiles: List<TileContent>, brush: Paint, dark: Boolean, scale: Float, dp: Float) {
    val colors = if (dark) night else day
    fun layer(index: Int, ink: Int, width: Float = 0f) {
        brush.color = ink or 0xff000000.toInt()
        brush.style = if (width > 0) Paint.Style.STROKE else Paint.Style.FILL
        brush.strokeWidth = width
        for (tile in tiles) tile.paths[index]?.let { canvas.drawPath(it, brush) }
    }
    layer(2,colors[2])
    layer(0,colors[0])
    layer(1,colors[1])
    val px = dp / scale
    layer(10, colors[1], max(1.6f,px))
    layer(3,colors[3])
    val ink = if (dark) 0x526989 else 0xfffdf7
    layer(4,if (dark) 0x304661 else ink, max(.95f,.8f*px))
    layer(5,ink,max(2.9f,px))
    layer(6,ink,max(4f,1.35f*px))
    layer(7,ink,max(4.5f,1.65f*px))
    layer(8,ink,max(5f,1.9f*px))
    layer(9,ink,max(5.5f,2.1f*px))
}

data class VisibleName(val name: String, val at: Offset, val angle: Float, val size: Float, val bold: Boolean)

fun atlasLabels(tiles: List<TileContent>, frame: Frame, zoom: Float, dp: Float, w: Float, h: Float,
                occupied: MutableList<RectF>, paint: Paint): List<VisibleName> {
    val candidates = mutableListOf<MapLabel>()
    for (tile in tiles) for (label in tile.labels) {
        when (label.kind) {
            20 -> if (zoom > .38f) continue
            21 -> if (zoom > .65f || zoom < .021f) continue
            22 -> if (zoom > 1f || zoom < .13f) continue
            24 -> if (zoom < .78f) continue
            25 -> if (zoom < 1.65f) continue
        }
        val point = frame.screen(label.point)
        if (point.x in 0f..w && point.y in 0f..h) candidates.add(label)
    }
    val output = mutableListOf<VisibleName>()
    val seen = hashSetOf<String>()
    val houseNumbers = mutableListOf<Offset>()
    candidates.sortBy {
        when (it.kind) {
            20,21,23 -> 0
            22,26 -> 1
            24 -> 6
            25 -> 10
            else -> 11 - it.kind
        }
    }
    for (candidate in candidates) {
        val number = candidate.kind == 25
        if (!number && candidate.name in seen) continue
        val p = frame.screen(candidate.point)
        if (number && houseNumbers.any { (it - p).getDistance() < 30*dp }) continue
        val name = if (candidate.kind == 23) "М · " + candidate.name else candidate.name
        val prominent = candidate.kind in 20..23
        val size = when {
            number -> 10f
            prominent -> 13f
            else -> 11f
        } * dp
        paint.textSize = size
        paint.isFakeBoldText = prominent
        val half = paint.measureText(name)/2 + 3*dp
        val a = Math.toRadians(candidate.angle.toDouble())
        val dx = abs(cos(a)).toFloat()*half + abs(sin(a)).toFloat()*size*.75f
        val dy = abs(sin(a)).toFloat()*half + abs(cos(a)).toFloat()*size*.75f
        val box = RectF(p.x-dx,p.y-dy,p.x+dx,p.y+dy)
        if (box.left < 2*dp || box.right>w-2*dp || box.top<0 || box.bottom>h-18*dp ||
            occupied.any { RectF.intersects(it,box) }) continue
        output.add(VisibleName(name,p,candidate.angle.toFloat(),size,prominent))
        if (number) houseNumbers.add(p) else seen.add(candidate.name)
        occupied.add(box)
        if (output.size >= 100) break
    }
    return output
}
