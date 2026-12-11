package com.thesis_capsule.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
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
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.thesis_capsule.MainActivity
import com.thesis_capsule.R
import com.thesis_capsule.ThesisCapsuleApp
import com.thesis_capsule.capsule.Capsule
import com.thesis_capsule.ui.formatChange
import com.thesis_capsule.ui.formatPrice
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
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(28.dp)
            .clickable(actionStartActivity(MainActivity.intent(context, capsule?.id)))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (capsule == null) {
            Waves { Image(ImageProvider(R.drawable.ic_mic), null, GlanceModifier.size(40.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary)) }
            Spacer(GlanceModifier.width(16.dp))
            Column {
                Line("No sealed capsule", size = 18, bold = true)
                Line("Tap to say why you're buying a token", muted = true, lines = 2)
            }
            return@Row
        }
        val numbers = capsule.content.numbers
        Waves {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val (value, unit) = widgetNumber(System.currentTimeMillis(), capsule.content.opensAt)
                Text(value, maxLines = 1, style = TextStyle(GlanceTheme.colors.onPrimary, if (value.length > 3) 18.sp else 32.sp, FontWeight.Bold))
                if (unit.isNotEmpty()) Text(unit, maxLines = 1, style = TextStyle(GlanceTheme.colors.onPrimary, 13.sp, FontWeight.Medium))
            }
        }
        Spacer(GlanceModifier.width(16.dp))
        Column(GlanceModifier.defaultWeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                tokenImage(numbers.image)?.let {
                    Image(ImageProvider(it), contentDescription = null, modifier = GlanceModifier.size(24.dp).cornerRadius(12.dp))
                    Spacer(GlanceModifier.width(8.dp))
                }
                Line(numbers.name, size = 18, bold = true)
            }
            Line(claimText(capsule, showClaim))
            val latest = price?.takeIf { it.tokenId == numbers.id }
            if (latest != null) {
                Line("${formatPrice(latest.price)}, ${formatChange(numbers.price, latest.price)} since sealed")
            }
            Line(opensText(System.currentTimeMillis(), capsule.content.opensAt), size = 12, muted = true)
            Line(if (latest == null) "Waiting for CoinGecko's price" else "Data by CoinGecko, ${formatTime(latest.time)}", size = 11, muted = true)
        }
    }
}

@Composable
private fun Waves(content: @Composable () -> Unit) = Box(GlanceModifier.size(88.dp), contentAlignment = Alignment.Center) {
    Image(ImageProvider(R.drawable.ic_waves), null, GlanceModifier.fillMaxSize(), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
    content()
}

@Composable
private fun Line(text: String, size: Int = 14, bold: Boolean = false, muted: Boolean = false, lines: Int = 1) = Text(
    text,
    maxLines = lines,
    style = TextStyle(
        color = if (muted) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface,
        fontSize = size.sp,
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

/** Whole days for the big number, for the same reason as in [opensText]. */
fun widgetNumber(now: Long, opensAt: Long, zone: ZoneId = ZoneId.systemDefault()): Pair<String, String> {
    if (now >= opensAt) return "Ready" to ""
    return when (val days = daysBetween(now, opensAt, zone)) {
        0L -> "Today" to ""
        1L -> "1" to "day"
        else -> "$days" to "days"
    }
}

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
