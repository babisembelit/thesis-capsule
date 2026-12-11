package com.thesis_capsule.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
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
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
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
import com.thesis_capsule.ui.theme.InkDark
import com.thesis_capsule.ui.theme.InkLight
import com.thesis_capsule.ui.theme.LetterDark
import com.thesis_capsule.ui.theme.LetterLight
import com.thesis_capsule.ui.theme.MutedDark
import com.thesis_capsule.ui.theme.MutedLight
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
            Content(capsules.orEmpty().nextToOpen(), price, showClaim)
        }
    }
}

// The same colours as in the app, by day and by night.
private val paper = ColorProvider(LetterLight, LetterDark)
private val ink = ColorProvider(InkLight, InkDark)
private val mutedInk = ColorProvider(MutedLight, MutedDark)

@Composable
private fun Content(capsule: Capsule?, price: LatestPrice?, showClaim: Boolean) {
    val context = LocalContext.current
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(paper)
            .cornerRadius(24.dp)
            .clickable(actionStartActivity(MainActivity.intent(context, capsule?.id)))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (capsule == null) {
            Image(ImageProvider(R.drawable.ic_seal), contentDescription = null, modifier = GlanceModifier.size(44.dp))
            Spacer(GlanceModifier.height(8.dp))
            Line("No sealed capsule", size = 16, serif = true)
            Line("Tap to say why you're buying a token", muted = true)
            return@Column
        }
        val numbers = capsule.content.numbers
        Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
            tokenImage(numbers.image)?.let {
                Image(ImageProvider(it), contentDescription = null, modifier = GlanceModifier.size(36.dp).cornerRadius(18.dp))
                Spacer(GlanceModifier.width(12.dp))
            }
            Column(GlanceModifier.defaultWeight()) {
                Line(numbers.name, size = 16, serif = true)
                Line(opensText(System.currentTimeMillis(), capsule.content.opensAt), muted = true)
            }
            Spacer(GlanceModifier.width(8.dp))
            Image(ImageProvider(R.drawable.ic_seal), contentDescription = null, modifier = GlanceModifier.size(44.dp))
        }
        Spacer(GlanceModifier.height(8.dp))
        Line(claimText(capsule, showClaim))
        val latest = price?.takeIf { it.tokenId == numbers.id }
        if (latest != null) {
            Line("${formatPrice(latest.price)}, ${formatChange(numbers.price, latest.price)} since sealed")
        }
        Spacer(GlanceModifier.height(4.dp))
        Line(if (latest == null) "Waiting for CoinGecko's price" else "Data by CoinGecko, ${formatTime(latest.time)}", size = 11, muted = true)
    }
}

@Composable
private fun Line(text: String, size: Int = 14, serif: Boolean = false, muted: Boolean = false) = Text(
    text,
    maxLines = 1,
    style = TextStyle(
        color = if (muted) mutedInk else ink,
        fontFamily = if (serif) FontFamily.Serif else null,
        fontSize = size.sp,
        fontWeight = if (serif) FontWeight.Bold else FontWeight.Normal,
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

/**
 * The widget may go hours without a redraw, so it counts only whole days and always names the date.
 */
fun opensText(now: Long, opensAt: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    if (now >= opensAt) return "Ready to open"
    fun day(time: Long) = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
    val days = ChronoUnit.DAYS.between(day(now), day(opensAt))
    val date = formatTime(opensAt, zone)
    return if (days >= 2) "$days days left, opens ${date.substringBefore(',')}" else "Opens $date"
}
