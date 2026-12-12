package com.thesis_capsule.capsule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.thesis_capsule.R
import com.thesis_capsule.ui.GroupRow
import com.thesis_capsule.ui.GroupTitle
import java.text.NumberFormat
import java.util.Locale

private fun Int.grouped(): String = NumberFormat.getIntegerInstance(Locale.US).format(this)

private fun pointsText(points: Int) = "${points.grouped()} ${if (points == 1) "point" else "points"}"

private val Score.rateText get() = percentRight?.let { "$it%" } ?: "–"

private val Score.cameTrueText get() =
    if (record.marked == 0) "Nothing marked yet" else "${record.right} of ${record.marked} came true"

private val Score.nextText get() = next?.let { "${pointsToNext!!.grouped()} points to ${it.label}" } ?: "You have the highest title"

@Composable
private fun Bar(score: Score, modifier: Modifier = Modifier) = LinearProgressIndicator(
    progress = { score.progress },
    modifier = modifier.fillMaxWidth().height(4.dp),
    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    strokeCap = StrokeCap.Round,
    gapSize = 0.dp,
    drawStopIndicator = {},
)

@Composable
private fun Chevron() = Icon(painterResource(R.drawable.ic_next), contentDescription = null, modifier = Modifier.size(20.dp))

/** The title and points beside the hit rate. On Home: plain text, no card. */
@Composable
fun ScoreColumns(score: Score, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(score.title.label, style = MaterialTheme.typography.titleLarge)
            Text(pointsText(score.points), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f)) {
            Text(score.rateText, style = MaterialTheme.typography.titleLarge)
            Text(score.cameTrueText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The Archive screen's card: the same two columns, a thin bar to the next title, and a tap to see more. */
@Composable
fun ScoreCard(score: Score, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(score.title.label, style = MaterialTheme.typography.titleLarge)
                    Text(pointsText(score.points), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                VerticalDivider(Modifier.fillMaxHeight().padding(horizontal = 12.dp))
                Column(Modifier.weight(1f)) {
                    Text(score.rateText, style = MaterialTheme.typography.titleLarge)
                    Text(score.cameTrueText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Chevron()
            }
            Bar(score, Modifier.padding(top = 12.dp, end = 20.dp))
            Text(score.nextText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** The row at the top of Wallet and settings. */
@Composable
fun PointsRow(score: Score, onClick: () -> Unit) {
    GroupRow(0, 1, onClick = onClick) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(score.title.label, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(pointsText(score.points), style = MaterialTheme.typography.titleMedium)
            }
            Bar(score, Modifier.padding(top = 10.dp))
            Text(score.nextText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
        Chevron()
    }
}

/** What the next title needs besides points, and whether the user has it. */
private fun Score.needsText(next: Title): String? {
    val needs = buildList {
        if (next.marked > 0) add("${next.marked} marked claims")
        if (next.percentRight > 0) add("${next.percentRight}% right")
    }
    if (needs.isEmpty()) return null
    val missing = buildList {
        if (record.marked < next.marked) add("You have ${record.marked} marked.")
        if (next.percentRight > 0 && (percentRight ?: 0) < next.percentRight) add("You're at ${percentRight ?: 0}%.")
    }
    val have = if (missing.isEmpty()) if (needs.size == 1) "You have it." else "You have both." else missing.joinToString(" ")
    return "It also needs ${needs.joinToString(" and ")}. $have"
}

private fun Title.needsLine(): String? = buildList {
    if (marked > 0) add("$marked marked claims")
    if (percentRight > 0) add("$percentRight% right")
}.takeIf { it.isNotEmpty() }?.joinToString(" and ")?.let { "Also needs $it" }

/** Title, points and hit rate; the next title; all titles; and how points work. */
@Composable
fun PointsScreen(score: Score, modifier: Modifier = Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        Column(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp)) {
            Text(score.title.label, style = MaterialTheme.typography.displaySmall)
            Text(
                "${pointsText(score.points)} · " +
                    if (score.record.marked == 0) "nothing marked yet" else "${score.record.right} of ${score.record.marked} claims came true",
                color = muted,
            )
        }

        score.next?.let { next ->
            GroupRow(0, 1, modifier = Modifier.padding(top = 20.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Next: ${next.label}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Bar(score)
                    Text("${score.pointsToNext!!.grouped()} points to go.")
                    score.needsText(next)?.let { Text(it, color = muted) }
                }
            }
        }

        GroupTitle("All titles")
        GroupRow(0, 1) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Title.entries.forEach { title ->
                    val isYours = title == score.title
                    val color = if (title.ordinal > score.title.ordinal) muted else MaterialTheme.colorScheme.onSurface
                    Column {
                        Row {
                            Text(
                                if (isYours) "${title.label} · you" else title.label,
                                fontWeight = if (isYours) FontWeight.SemiBold else null,
                                color = color,
                                modifier = Modifier.weight(1f),
                            )
                            Text(pointsText(title.points), fontWeight = if (isYours) FontWeight.SemiBold else null, color = color)
                        }
                        title.needsLine()?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
                    }
                }
            }
        }

        GroupTitle("How points work")
        val rules = listOf(
            "Right or wrong" to "\"Goes up\" or \"goes down\": +10 if right, −10 if wrong.",
            "Bigger claims earn more" to "\"Rises at least 50%\" earns 10 + half of 50 = +35. At most +100. Wrong is still −10.",
            "Longer waits count more" to "Under a day ×0.5 · up to 7 days ×1 · up to 30 days ×1.5 · longer ×2. Both ways.",
            "No points" to "When CoinGecko has no data, when a claim is already true as you seal it, and for the sample.",
            "Never below 0" to "Your score starts at 0 and stops there.",
        )
        rules.forEachIndexed { i, (title, text) ->
            GroupRow(i, rules.size) {
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = muted)
                }
            }
        }
        Text(
            "Points are a record of how good your reasons were. They have no money value and stay on this phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = muted,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
        )
    }
}
