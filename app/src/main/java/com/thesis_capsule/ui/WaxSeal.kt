package com.thesis_capsule.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp

// Wax is red whatever the wallpaper is, like on the app's icon.
private val Wax = Color(0xFFA81E32)
private val WaxDent = Color(0xFF971A2C)
private val WaxRing = Color(0xFFF2B9BF)
private val WaxText = Color(0xFFFFE9EB)

/** The outline of the wax on the icon, in a square of [PATH_SIZE]. */
private const val WAX_PATH =
    "M36,4c6,0 8,4 13,5s10,1 13,6 1,9 4,14 4,8 2,14 -6,7 -9,12 -4,9 -10,11 -8,-1 -14,0 -9,3 -14,0 -6,-7 -10,-10 -8,-6 -8,-12 3,-8 4,-14 -1,-10 4,-14 9,-2 13,-5 6,-7 12,-7z"
private const val PATH_SIZE = 72f

/** Where the wax breaks, from top to bottom, in the same square. */
private val crackLine = listOf(39f to -20f, 39f to 2f, 33f to 12f, 41f to 25f, 32f to 37f, 40f to 49f, 33f to 62f, 37f to 92f)

/**
 * A wax seal with the time left pressed into it, such as "29 days". It splits in two as [crack] goes
 * to 1, and the halves drop and fade as [fall] goes to 1. The same time is always written out beside it.
 */
@Composable
fun WaxSeal(value: String, unit: String, size: Dp, modifier: Modifier = Modifier, crack: () -> Float = { 0f }, fall: () -> Float = { 0f }) {
    Box(modifier.size(size).clearAndSetSemantics {}) {
        WaxHalf(value, unit, size, side = -1, crack, fall)
        WaxHalf(value, unit, size, side = 1, crack, fall)
    }
}

/** The left ([side] -1) or right (1) half. Until it breaks, the left one draws the whole seal, so no seam shows. */
@Composable
private fun WaxHalf(value: String, unit: String, size: Dp, side: Int, crack: () -> Float, fall: () -> Float) {
    val wax = remember { PathParser().parsePathString(WAX_PATH).toPath() }
    val half = remember(side) {
        Path().apply {
            val edge = if (side < 0) -60f else PATH_SIZE + 60f
            moveTo(edge, crackLine.first().second)
            crackLine.forEach { (x, y) -> lineTo(x, y) }
            lineTo(edge, crackLine.last().second)
            close()
        }
    }
    val density = LocalDensity.current
    // Sized to the seal, not to the font setting: it must fit inside.
    fun text(part: Float) = with(density) { (size * part).toSp() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                val step = this.size.width / PATH_SIZE
                translationX = side * (crack() * 3.5f + fall() * 12) * step
                translationY = fall() * (if (side < 0) 46 else 51) * step
                rotationZ = side * (crack() * 6 + fall() * 30)
                alpha = 1 - ((fall() - 0.6f) / 0.4f).coerceIn(0f, 1f)
            }
            .drawWithContent {
                if (crack() == 0f) {
                    if (side < 0) drawContent()
                } else {
                    val scaled = Path().apply {
                        addPath(half)
                        transform(Matrix().apply { scale(this@drawWithContent.size.width / PATH_SIZE, this@drawWithContent.size.width / PATH_SIZE) })
                    }
                    clipPath(scaled) { this@drawWithContent.drawContent() }
                }
            }
            .drawBehind {
                drawContext.canvas.save()
                drawContext.transform.scale(this.size.width / PATH_SIZE, this.size.width / PATH_SIZE, Offset.Zero)
                val middle = Offset(PATH_SIZE / 2, PATH_SIZE / 2)
                drawPath(wax, Wax)
                drawCircle(WaxDent, radius = 23.5f, center = middle)
                drawCircle(WaxRing, radius = 25f, center = middle, style = Stroke(2f))
                drawContext.canvas.restore()
            },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val number = if (value.length > 3) 0.18f else 0.28f
            Text(value, color = WaxText, fontSize = text(number), lineHeight = text(number), fontWeight = FontWeight.Bold, maxLines = 1)
            if (unit.isNotEmpty()) Text(unit, color = WaxText, fontSize = text(0.11f), lineHeight = text(0.13f), fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}
