package com.thesis_capsule.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.thesis_capsule.R
import com.thesis_capsule.ui.theme.capsuleColors

/** The main action of a screen. */
@Composable
fun WaxButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
    minHeight: Dp = 54.dp,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.capsuleColors.wax, contentColor = Color.White),
        modifier = modifier.heightIn(min = minHeight),
    ) { ButtonContent(text, icon, MaterialTheme.typography.titleMedium) }
}

/** Every other action. Its border is as dark as its text, so that it is easy to find. */
@Composable
fun InkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
    /** Below 48 dp Compose still keeps a touch area of 48 dp around it. */
    minHeight: Dp = 48.dp,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = ink),
        border = BorderStroke(1.5.dp, if (enabled) ink else ink.copy(alpha = 0.3f)),
        modifier = modifier.heightIn(min = minHeight),
    ) { ButtonContent(text, icon, MaterialTheme.typography.labelLarge) }
}

@Composable
private fun ButtonContent(text: String, @DrawableRes icon: Int?, style: TextStyle) {
    icon?.let {
        Icon(painterResource(it), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
    }
    Text(text, style = style, textAlign = TextAlign.Center)
}

/** A sheet of paper. */
@Composable
fun Letter(modifier: Modifier = Modifier, spacing: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(spacing), content = content)
    }
}

/** The wax seal. [broken] goes from 0 (whole) to 1 (cracked in two). */
@Composable
fun Seal(size: Dp, modifier: Modifier = Modifier, broken: Float = 0f) {
    val wax = painterResource(R.drawable.ic_seal)
    Canvas(modifier.size(size)) {
        if (broken == 0f) {
            with(wax) { draw(this@Canvas.size) }
            return@Canvas
        }
        val width = this.size.width
        val height = this.size.height
        // The crack runs from top to bottom in a zigzag. Each half is the same picture, cut along it.
        val crack = listOf(0.56f to -0.1f, 0.47f to 0.24f, 0.57f to 0.42f, 0.44f to 0.6f, 0.54f to 0.78f, 0.46f to 1.1f)
        listOf(-1f, 1f).forEach { side ->
            val half = Path().apply {
                moveTo(width * (0.5f + side * 0.7f), -0.1f * height)
                crack.forEach { (x, y) -> lineTo(width * x, height * y) }
                lineTo(width * (0.5f + side * 0.7f), 1.1f * height)
                close()
            }
            withTransform({
                translate(left = side * broken * 0.05f * width, top = (if (side > 0) broken * 0.05f else 0f) * height)
                rotate(side * broken * 9f, pivot = Offset(width / 2, height))
            }) {
                clipPath(half) { with(wax) { draw(this@Canvas.size) } }
            }
        }
    }
}

/** Right or wrong, with a tick or a cross so that it does not depend on colour. */
@Composable
fun MarkBadge(text: String, isRight: Boolean?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.capsuleColors
    val (container, content) = when (isRight) {
        true -> colors.rightContainer to colors.right
        false -> colors.wrongContainer to colors.wrong
        null -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurface
    }
    Surface(modifier = modifier, shape = MaterialTheme.shapes.small, color = container, contentColor = content) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            isRight?.let {
                Icon(painterResource(if (it) R.drawable.ic_right else R.drawable.ic_wrong), contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** A recording as bars. [levels] go from 0 to 1, and the bars up to [done] are darker. Empty places are dots. */
@Composable
fun Waveform(levels: List<Float>, modifier: Modifier = Modifier, places: Int = levels.size, done: Float = 1f) {
    val dark = MaterialTheme.colorScheme.primary
    val light = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
    Canvas(modifier) {
        if (places == 0) return@Canvas
        val step = size.width / places
        val bar = step * 0.56f
        repeat(places) { i ->
            val level = levels.getOrNull(i)
            val height = (size.height * (level ?: 0f)).coerceAtLeast(bar)
            drawRoundRect(
                color = if (level != null && (i + 0.5f) / places <= done) dark else light,
                topLeft = Offset(i * step + (step - bar) / 2, (size.height - height) / 2),
                size = Size(bar, height),
                cornerRadius = CornerRadius(bar / 2),
            )
        }
    }
}
