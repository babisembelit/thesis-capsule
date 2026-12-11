package com.thesis_capsule.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.thesis_capsule.MainActivity
import com.thesis_capsule.R
import com.thesis_capsule.ThesisCapsuleApp
import com.thesis_capsule.capsule.Capsule
import com.thesis_capsule.ui.formatChange
import com.thesis_capsule.ui.formatTime
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

class CapsuleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = CapsuleWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetWorker.start(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetWorker.stop(context)
    }
}

/** Shows the capsule that opens next. A tap opens it in the app. */
class CapsuleWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as ThesisCapsuleApp
        app.store.load()
        provideContent {
            val capsules by app.store.capsules.collectAsState()
            val showClaim by app.widget.showClaim.collectAsState()
            val price by app.widget.price.collectAsState()
            // Without colours of its own, the theme follows the wallpaper like the app does.
            GlanceTheme { Content(capsules.orEmpty().nextToOpen(), price, showClaim) }
        }
    }
}

@Composable
private fun Content(capsule: Capsule?, price: LatestPrice?, showClaim: Boolean) {
    val context = LocalContext.current
    val colors = GlanceTheme.colors
    val now = System.currentTimeMillis()
    val isReady = capsule != null && now >= capsule.content.opensAt
    // Home screens give the same two cells different heights. On a low one, less is shown.
    val height = LocalSize.current.height
    val isLow = height < 28.dp + 150.dp * textScale()
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(if (isReady) colors.primaryContainer else colors.widgetBackground)
            .cornerRadius(28.dp)
            .clickable(actionStartActivity(MainActivity.intent(context, capsule?.id)))
            .padding(horizontal = side(), vertical = if (isLow) 10.dp else 14.dp),
    ) {
        if (capsule == null) {
            Image(ImageProvider(R.drawable.ic_seal), null, GlanceModifier.size(if (isLow) 36.dp else 48.dp))
            Spacer(GlanceModifier.defaultWeight())
            Line("No sealed capsule", size = if (isLow) 16 else 20, bold = true, lines = 2)
            Line("Tap to say why you're buying a token", size = 12, color = colors.onSurfaceVariant, lines = 2)
            return@Column
        }
        val numbers = capsule.content.numbers
        val opensAt = capsule.content.opensAt
        val text = if (isReady) colors.onPrimaryContainer else colors.onSurface
        val muted = if (isReady) colors.onPrimaryContainer else colors.onSurfaceVariant
        val latest = price?.takeIf { it.tokenId == numbers.id }
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            tokenImage(numbers.image)?.let {
                val size = if (isLow) 22.dp else 28.dp
                Image(ImageProvider(it), contentDescription = null, modifier = GlanceModifier.size(size).cornerRadius(size / 2))
                Spacer(GlanceModifier.width(8.dp))
            }
            Line(numbers.name, size = 16, bold = true, color = text)
        }
        Spacer(GlanceModifier.defaultWeight())
        if (isReady) {
            Line("Were you right?", size = if (isLow) 17 else 21, bold = true, color = text, lines = if (isLow) 1 else 2)
            Line(claimText(capsule, showClaim), size = 13, color = text)
        } else {
            Line(claimText(capsule, showClaim), size = 16, bold = true, color = text, lines = if (isLow) 1 else 2)
            if (latest != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Line(formatChange(numbers.price, latest.price), size = 14, bold = true, color = text)
                    Spacer(GlanceModifier.width(4.dp))
                    Line("price so far", size = 12, color = muted)
                }
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        TimeBar(timePassed(capsule.sealedAt ?: capsule.content.createdAt, now, opensAt), opensText(now, opensAt), isReady)
        val (left, day) = barLabels(now, opensAt)
        Row(GlanceModifier.fillMaxWidth()) {
            // The same colour as the part of the bar it counts.
            Line(left, size = 13, bold = true, color = if (isReady) text else colors.primary, modifier = GlanceModifier.defaultWeight())
            Line(day, size = 13, color = muted)
        }
        if (!isLow) Spacer(GlanceModifier.defaultWeight())
        Line(latest?.let { "Data by CoinGecko, ${shortTime(now, it.time)}" } ?: "Waiting for CoinGecko's price", size = 11, color = muted)
    }
}

/** From sealing to opening. The seal is today, and the colour after it is the time left. */
@Composable
private fun TimeBar(passed: Float, description: String, isReady: Boolean) {
    val colors = GlanceTheme.colors
    val width = LocalSize.current.width - side() * 2
    val sealAt = (width - SEAL) * passed
    Box(GlanceModifier.fillMaxWidth().height(SEAL).semantics { contentDescription = description }, contentAlignment = Alignment.CenterStart) {
        Box(GlanceModifier.fillMaxWidth().height(BAR).cornerRadius(BAR / 2).background(if (isReady) colors.widgetBackground else colors.secondaryContainer)) {}
        if (!isReady) {
            Box(GlanceModifier.fillMaxWidth().padding(start = sealAt + SEAL / 2)) {
                Box(GlanceModifier.fillMaxWidth().height(BAR).cornerRadius(BAR / 2).background(colors.primary)) {}
            }
        }
        Box(GlanceModifier.padding(start = sealAt)) {
            Image(ImageProvider(R.drawable.ic_seal), contentDescription = null, modifier = GlanceModifier.size(SEAL))
        }
    }
}

private val SEAL = 32.dp
private val BAR = 10.dp

/** The space left and right of the content. */
@Composable
private fun side() = if (LocalSize.current.width < 160.dp) 12.dp else 16.dp

/** How much to grow the text: with the phone's text size, as far as two cells have room for the longest line. */
@Composable
private fun textScale(): Float {
    val room = (LocalSize.current.width - side() * 2) / 128.dp
    return LocalContext.current.resources.configuration.fontScale.coerceAtMost(minOf(1.15f, room))
}

/** A text size that stays [size] whatever the phone's text size is. */
private fun fixedSize(context: Context, size: Dp): TextUnit = with(Density(context)) { size.toSp() }

@Composable
private fun Line(
    text: String,
    size: Int,
    bold: Boolean = false,
    color: ColorProvider = GlanceTheme.colors.onSurface,
    lines: Int = 1,
    modifier: GlanceModifier = GlanceModifier,
) = Text(
    text,
    modifier,
    maxLines = lines,
    style = TextStyle(
        color = color,
        fontSize = fixedSize(LocalContext.current, size.dp * textScale()),
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    ),
)

@Composable
private fun tokenImage(url: String?): Bitmap? {
    val context = LocalContext.current
    val image by produceState<Bitmap?>(null, url) {
        val request = ImageRequest.Builder(context).data(url).size(128).allowHardware(false).build()
        value = url?.let { SingletonImageLoader.get(context).execute(request).image?.toBitmap() }
    }
    return image
}

fun claimText(capsule: Capsule, showClaim: Boolean): String {
    val claims = capsule.content.claims
    val more = claims.size - 1
    return when {
        showClaim -> claims.first().describe() + if (more > 0) " +$more more" else ""
        more > 0 -> "${claims.size} claims sealed"
        else -> "1 claim sealed"
    }
}

/** How much of the time between sealing and opening is over, from 0 to 1. Whole days, like the words under the bar. */
fun timePassed(sealedAt: Long, now: Long, opensAt: Long, zone: ZoneId = ZoneId.systemDefault()): Float {
    if (now >= opensAt) return 1f
    val all = daysBetween(sealedAt, opensAt, zone)
    // A capsule for later today has no whole days to count.
    if (all <= 0) return 0f
    return (1 - daysBetween(now, opensAt, zone).toFloat() / all).coerceIn(0f, LAST_DAY)
}

/** On the last day some colour is still left, because the capsule is not ready yet. */
private const val LAST_DAY = 0.94f

/** The words under the bar: what is left, and the day or time it opens. */
fun barLabels(now: Long, opensAt: Long, zone: ZoneId = ZoneId.systemDefault()): Pair<String, String> {
    if (now >= opensAt) return "Ready to open" to ""
    return when (val days = daysBetween(now, opensAt, zone)) {
        0L -> "Opens today" to formatTime(opensAt, zone).substringAfter(", ")
        1L -> "1 day left" to shortDate(opensAt, zone)
        else -> "$days days left" to shortDate(opensAt, zone)
    }
}

/** When the price is from: the time today, or the day before that. */
fun shortTime(now: Long, time: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    if (daysBetween(time, now, zone) == 0L) formatTime(time, zone).substringAfter(", ") else shortDate(time, zone)

private fun shortDate(time: Long, zone: ZoneId) = formatTime(time, zone).substringBeforeLast(' ').substringBeforeLast(' ')

/**
 * The widget may go hours without a redraw, so it counts only whole days and always names the date.
 */
fun opensText(now: Long, opensAt: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    if (now >= opensAt) return "Ready to open"
    val days = daysBetween(now, opensAt, zone)
    val date = formatTime(opensAt, zone)
    return if (days >= 2) "$days days left, opens ${date.substringBefore(',')}" else "Opens $date"
}

private fun daysBetween(from: Long, to: Long, zone: ZoneId): Long {
    fun day(time: Long) = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
    return ChronoUnit.DAYS.between(day(from), day(to))
}
