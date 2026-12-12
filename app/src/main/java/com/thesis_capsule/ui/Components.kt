package com.thesis_capsule.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.thesis_capsule.R
import com.thesis_capsule.ui.theme.rightColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The main action of a screen. */
@Composable
fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, @DrawableRes icon: Int? = null) =
    SpringButton(text, onClick, modifier, enabled, icon, 64.dp, MaterialTheme.typography.titleMedium, ButtonDefaults.buttonColors())

/** Every other action. Filled, so that it is easy to find. */
@Composable
fun SoftButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
    /** Below 48 dp Compose still keeps a touch area of 48 dp around it. */
    minHeight: Dp = 48.dp,
) = SpringButton(text, onClick, modifier, enabled, icon, minHeight, MaterialTheme.typography.labelLarge, ButtonDefaults.filledTonalButtonColors())

/** For use on a coloured panel, where a tonal button would not stand out. */
@Composable
fun QuietButton(text: String, onClick: () -> Unit, enabled: Boolean = true) = SpringButton(
    text, onClick, Modifier, enabled, null, 48.dp, MaterialTheme.typography.labelLarge,
    ButtonDefaults.buttonColors(MaterialTheme.colorScheme.surfaceBright, MaterialTheme.colorScheme.onSurface),
)

/** A filled text field without a line or border. */
@Composable
fun SoftTextField(value: String, onValueChange: (String) -> Unit, label: String, singleLine: Boolean = false) = TextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label) },
    singleLine = singleLine,
    minLines = if (singleLine) 1 else 2,
    shape = SoftFieldShape,
    colors = softFieldColors(),
    modifier = Modifier.fillMaxWidth(),
)

val SoftFieldShape = RoundedCornerShape(24.dp)

@Composable
fun softFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
    errorContainerColor = MaterialTheme.colorScheme.surfaceBright,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
)

/** A round button whose corners spring in while it is pressed. */
@Composable
private fun SpringButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    @DrawableRes icon: Int?,
    minHeight: Dp,
    style: TextStyle,
    colors: ButtonColors,
) {
    val touches = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = pressShape(touches, round = minHeight / 2, pressed = minHeight / 5),
        colors = colors,
        interactionSource = touches,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        modifier = modifier.heightIn(min = minHeight),
    ) {
        icon?.let {
            Icon(painterResource(it), contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = style, textAlign = TextAlign.Center)
    }
}

@Composable
fun pressShape(touches: MutableInteractionSource, round: Dp, pressed: Dp): Shape {
    val isPressed by touches.collectIsPressedAsState()
    val corner by animateDpAsState(
        if (isPressed) pressed else round,
        spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
        label = "corner",
    )
    return RoundedCornerShape(corner.coerceAtLeast(0.dp))
}

/** The name of a group of rows. */
@Composable
fun GroupTitle(text: String, modifier: Modifier = Modifier, count: Int? = null) = Text(
    if (count == null) AnnotatedString(text) else buildAnnotatedString {
        append(text)
        withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Normal)) { append("  $count") }
    },
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.primary,
    modifier = modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
)

/**
 * A row in a group, like in Android's settings. The outer corners of the group are round and the
 * inner ones nearly square, so rows belong together without lines or borders.
 */
@Composable
fun GroupRow(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surfaceBright,
    contentColor: Color = contentColorFor(color),
    content: @Composable RowScope.() -> Unit,
) {
    val top = if (index == 0) 24.dp else 6.dp
    val bottom = if (index == count - 1) 24.dp else 6.dp
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    val row = @Composable {
        Row(
            Modifier.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
    val all = modifier.fillMaxWidth().padding(bottom = if (index == count - 1) 0.dp else 2.dp)
    if (onClick == null) Surface(all, shape, color, contentColor, content = row)
    else Surface(onClick, all, shape = shape, color = color, contentColor = contentColor, content = row)
}

/** A round shape with soft waves. [depth] is the size of the waves and [turn] turns it, in degrees. */
fun Modifier.waves(color: Color, count: Int = 9, depth: () -> Float = { 0.05f }, turn: () -> Float = { 0f }) = drawBehind {
    val radius = size.minDimension / 2
    val wave = depth()
    val start = turn() * PI / 180
    val path = Path()
    repeat(180) { i ->
        val angle = i * 2 * PI / 180
        val distance = radius * (1 - wave + wave * cos(count * angle))
        val x = center.x + (distance * cos(angle + start)).toFloat()
        val y = center.y + (distance * sin(angle + start)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}

/** A big number in a wavy shape, such as "29 days". The same is always written out in text beside it. */
@Composable
fun BigNumber(value: String, unit: String, size: Dp, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val density = LocalDensity.current
    // Sized to the shape, not to the font setting: it must fit inside.
    fun text(part: Float) = with(density) { (size * part).toSp() }
    Box(
        modifier.size(size).waves(color).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val content = contentColorFor(color)
            val number = if (value.length > 3) 0.22f else 0.36f
            // Larger in small shapes, where it would be too small to read.
            val label = if (size < 80.dp) 0.19f else 0.14f
            Text(value, color = content, fontSize = text(number), lineHeight = text(number), fontWeight = FontWeight.Bold, maxLines = 1)
            if (unit.isNotEmpty()) Text(unit, color = content, fontSize = text(label), lineHeight = text(label * 1.15f), fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

/** A tick or a cross in a circle, so that right and wrong do not depend on colour. */
@Composable
fun MarkIcon(isRight: Boolean, size: Dp = 40.dp) {
    val right = MaterialTheme.rightColors
    val (circle, sign) = if (isRight) right.content to right.container else MaterialTheme.colorScheme.run { onErrorContainer to errorContainer }
    Box(Modifier.size(size).background(circle, CircleShape), contentAlignment = Alignment.Center) {
        Icon(
            painterResource(if (isRight) R.drawable.ic_right else R.drawable.ic_wrong),
            contentDescription = null,
            tint = sign,
            modifier = Modifier.size(size * 0.6f),
        )
    }
}

/** A recording as bars. [levels] go from 0 to 1, and the bars up to [done] are stronger. Empty places are dots. */
@Composable
fun Waveform(levels: List<Float>, modifier: Modifier = Modifier, places: Int = levels.size, done: Float = 1f) {
    val strong = MaterialTheme.colorScheme.primary
    val light = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.clearAndSetSemantics {}) {
        if (places == 0) return@Canvas
        val step = size.width / places
        val bar = step * 0.6f
        repeat(places) { i ->
            val level = levels.getOrNull(i)
            val height = (size.height * (level ?: 0f)).coerceAtLeast(bar)
            drawRoundRect(
                color = if (level != null && (i + 0.5f) / places <= done) strong else light,
                topLeft = Offset(i * step + (step - bar) / 2, (size.height - height) / 2),
                size = Size(bar, height),
                cornerRadius = CornerRadius(bar / 2),
            )
        }
    }
}

/** Space that keeps the end of a list clear of a floating button. */
val FloatingSpace = 112.dp
