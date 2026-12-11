package com.thesis_capsule.capsule

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.thesis_capsule.R
import com.thesis_capsule.server.TokenNumbers
import com.thesis_capsule.token.CoinGeckoCredit
import com.thesis_capsule.token.TokenImage
import com.thesis_capsule.ui.InkButton
import com.thesis_capsule.ui.Letter
import com.thesis_capsule.ui.MarkBadge
import com.thesis_capsule.ui.Seal
import com.thesis_capsule.ui.Waveform
import com.thesis_capsule.ui.WaxButton
import com.thesis_capsule.ui.formatChange
import com.thesis_capsule.ui.formatDate
import com.thesis_capsule.ui.formatTime
import com.thesis_capsule.ui.formatTimeLeft
import com.thesis_capsule.ui.rememberNow
import com.thesis_capsule.ui.shortAddress
import com.thesis_capsule.ui.theme.capsuleColors
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    capsules: List<Capsule>?,
    sample: Capsule,
    draftSymbol: String?,
    onNew: () -> Unit,
    onContinue: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val now by rememberNow()
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (capsules?.isEmpty() == true) {
                item {
                    Letter(Modifier.padding(top = 8.dp), spacing = 16.dp) {
                        Seal(72.dp, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
                        Text(
                            "Say why you're buying a token, seal it, and let CoinGecko's numbers tell you later if you were right.",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
            val (opened, sealed) = capsules.orEmpty().partition { it.isOpen }
            if (sealed.isNotEmpty()) item { Heading("Sealed") }
            items(sealed, key = { it.id }) { CapsuleCard(it, now, onClick = { onOpen(it.id) }) }
            if (opened.isNotEmpty()) {
                item {
                    Heading("Archive")
                    RecordText(opened.record())
                }
            }
            items(opened, key = { it.id }) { CapsuleCard(it, now, onClick = { onOpen(it.id) }) }
            if (capsules != null) {
                item(key = sample.id) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Heading("See how a capsule opens")
                        CapsuleCard(sample, now, onClick = { onOpen(sample.id) })
                    }
                }
            }
        }
        Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            draftSymbol?.let {
                InkButton("Finish your $it capsule", onClick = onContinue, modifier = Modifier.fillMaxWidth())
            }
            WaxButton("New capsule", onClick = onNew, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Heading(text: String) =
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))

/** How often the claims in opened capsules came true. */
@Composable
private fun RecordText(record: Record) {
    Text(
        if (record.marked == 0) "None of your claims is marked yet."
        else "${record.right} of ${record.marked} claims came true, ${(100.0 * record.right / record.marked).roundToInt()}%",
        style = MaterialTheme.typography.titleMedium,
    )
    if (record.marked > 0 && record.unmarked > 0) {
        Text("${record.unmarked} not marked yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** How many claims of an open capsule were right and wrong. */
@Composable
private fun MarkCounts(results: Collection<ClaimResult>) {
    val counts = results.groupingBy { it.mark }.eachCount()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(Mark.RIGHT, Mark.WRONG).forEach { mark ->
            val count = counts[mark] ?: return@forEach
            val isRight = mark == Mark.RIGHT
            val color = with(MaterialTheme.capsuleColors) { if (isRight) right else wrong }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    painterResource(if (isRight) R.drawable.ic_right else R.drawable.ic_wrong),
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(18.dp),
                )
                Text("$count ${mark.label.lowercase()}", style = MaterialTheme.typography.labelLarge, color = color)
            }
        }
    }
}

/** A folded letter: closed with wax, or with the wax broken. */
@Composable
private fun CapsuleCard(capsule: Capsule, now: Long, onClick: () -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    val isReady = !capsule.isOpen && now >= capsule.content.opensAt
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, line),
    ) {
        Row(
            modifier = Modifier
                .drawBehind { if (!capsule.isOpen) drawFlap(line, Offset(size.width - (SEAL_END + SEAL_SIZE / 2).toPx(), size.height / 2)) }
                .padding(start = 14.dp, top = 14.dp, bottom = 14.dp, end = SEAL_END),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TokenImage(capsule.content.numbers.image, 40.dp)
            Column(Modifier.weight(1f)) {
                Text(capsule.content.numbers.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    capsule.content.claims.first().describe() + (capsule.content.claims.size - 1).let { if (it > 0) " +$it more" else "" },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (capsule.isOpen && capsule.results.isNotEmpty()) MarkCounts(capsule.results.values)
                Text(
                    capsule.statusText(now),
                    style = if (isReady) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall,
                    color = if (isReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Seal(SEAL_SIZE, broken = if (capsule.isOpen) 1f else 0f)
        }
    }
}

private val SEAL_SIZE = 52.dp
private val SEAL_END = 20.dp

/** The folds of an envelope that meet under the seal at [tip], from the two right corners. */
private fun DrawScope.drawFlap(color: Color, tip: Offset) {
    drawLine(color, Offset(size.width, 0f), tip, 1.dp.toPx())
    drawLine(color, Offset(size.width, size.height), tip, 1.dp.toPx())
}

private fun Capsule.statusText(now: Long): String = when {
    isSample -> if (isOpen) "Sample, opened" else "Sample, ready to open"
    openedEarly -> "Opened early, ${formatTime(openedAt!!)}"
    isOpen -> "Opened ${formatTime(openedAt!!)}"
    now >= content.opensAt -> "Ready to open"
    else -> "Opens ${formatTimeLeft(now, content.opensAt)} · ${formatTime(content.opensAt)}"
}

@Composable
fun CapsuleScreen(capsule: Capsule, findings: Findings, isPlaying: Boolean, actions: CapsuleViewModel, modifier: Modifier = Modifier) {
    LaunchedEffect(capsule.id) { if (capsule.isOpen) actions.check(capsule.id) }
    val now by rememberNow()
    DisposableEffect(capsule.id) { onDispose { actions.stopPlaying() } }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TokenImage(capsule.content.numbers.image, 48.dp)
                Column {
                    Text(capsule.content.numbers.name, style = MaterialTheme.typography.headlineSmall)
                    Text(capsule.statusText(now), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (capsule.isSample) SampleNotice(capsule)
            AnimatedContent(
                targetState = capsule.isOpen,
                transitionSpec = { fadeIn(tween(400, delayMillis = 100)) togetherWith fadeOut(tween(150)) },
                label = "opening",
            ) { isOpen ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (isOpen) OpenCapsule(capsule, findings, isPlaying, actions) else SealedCapsule(capsule, now, actions)
                }
            }
            if (!capsule.isSample) SealProofLine(capsule, findings.takeIf { capsule.isOpen }?.seal)
        }
        CoinGeckoCredit()
    }
}

@Composable
private fun SampleNotice(capsule: Capsule) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("This is a sample", style = MaterialTheme.typography.titleMedium)
        Text(
            "We wrote it later as an example, and it was never sealed on Solana. The numbers are CoinGecko's real ones " +
                "from ${formatDate(capsule.content.createdAt)} to ${formatDate(capsule.content.opensAt)}.",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** The back of a closed envelope. The seal is pressed on right after sealing, and cracks when [broken] goes to 1. */
@Composable
private fun Envelope(isNew: Boolean, broken: Float) {
    val line = MaterialTheme.colorScheme.outlineVariant
    val touch = LocalHapticFeedback.current
    var isPressed by rememberSaveable { mutableStateOf(!isNew) }
    val press = remember { Animatable(if (isPressed) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (isPressed) return@LaunchedEffect
        delay(350) // Until the page has arrived.
        press.animateTo(1f, tween(280, easing = FastOutLinearInEasing))
        touch.performHapticFeedback(HapticFeedbackType.LongPress)
        isPressed = true
    }
    Surface(
        modifier = Modifier.fillMaxWidth().height(176.dp),
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, line),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.drawBehind {
                val tip = Offset(size.width / 2, size.height / 2)
                val width = 1.dp.toPx()
                drawLine(line, Offset.Zero, tip, width)
                drawLine(line, Offset(size.width, 0f), tip, width)
                drawLine(line, Offset(0f, size.height), tip, width)
                drawLine(line, Offset(size.width, size.height), tip, width)
            },
        ) {
            Seal(
                size = 104.dp,
                broken = broken,
                modifier = Modifier.graphicsLayer {
                    alpha = (press.value * 2).coerceAtMost(1f)
                    scaleX = 1.8f - 0.8f * press.value
                    scaleY = scaleX
                },
            )
        }
    }
}

@Composable
private fun SealedCapsule(capsule: Capsule, now: Long, actions: CapsuleViewModel) {
    var confirming by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val touch = LocalHapticFeedback.current
    val broken = remember(capsule.id) { Animatable(0f) }
    fun open() {
        if (broken.isRunning) return
        scope.launch {
            touch.performHapticFeedback(HapticFeedbackType.LongPress)
            broken.animateTo(1f, tween(450))
            actions.open(capsule.id)
        }
    }

    Envelope(isNew = !capsule.isSample && now - capsule.content.createdAt < JUST_SEALED_MS, broken = broken.value)
    Text(
        if (capsule.content.audioSha256 != null) "Your recording and the numbers stay closed until it opens." else "The note and the numbers stay closed until it opens.",
    )
    if (now >= capsule.content.opensAt) WaxButton("Open capsule", onClick = ::open, modifier = Modifier.fillMaxWidth())
    capsule.content.claims.forEach { claim ->
        HorizontalDivider()
        Column {
            Text(claim.describe(), style = MaterialTheme.typography.titleMedium)
            Text("On ${formatTime(claim.dueAt)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (now < capsule.content.opensAt) {
        HorizontalDivider()
        ReminderLine()
        InkButton("Open early", onClick = { confirming = true }, modifier = Modifier.fillMaxWidth())
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Open it early?") },
            text = { Text("It will always be marked \"opened early\". Claims that aren't due yet stay unmarked until their date.") },
            confirmButton = { TextButton(onClick = { confirming = false; open() }) { Text("Open early") } },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Keep it sealed") } },
        )
    }
}

/** A capsule this new came straight from the wallet, so its seal is shown being pressed. */
private const val JUST_SEALED_MS = 3 * 60_000L

/** Says if a reminder will come, and offers to allow it. */
@Composable
private fun ReminderLine() {
    val context = LocalContext.current
    var isOn by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    var wasDenied by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        isOn = NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose {}
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        isOn = granted
        wasDenied = !granted
    }
    when {
        isOn -> Text("We'll remind you when it's time.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !wasDenied ->
            WaxButton("Remind me when it opens", onClick = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }, modifier = Modifier.fillMaxWidth())
        else -> {
            Text("Notifications are off for this app, so no reminder will come.")
            InkButton(
                "Open notification settings",
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                },
            )
        }
    }
}

@Composable
private fun OpenCapsule(capsule: Capsule, findings: Findings, isPlaying: Boolean, actions: CapsuleViewModel) {
    val content = capsule.content
    Letter(spacing = 12.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("To me, on ${formatDate(content.opensAt)}", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Seal(44.dp, broken = 1f)
        }
        if (content.note.isNotEmpty()) Text("“${content.note}”", style = MaterialTheme.typography.titleLarge)
        if (content.audioSha256 != null) {
            Recording(capsule.id, isPlaying, actions)
            InkButton(
                if (isPlaying) "Stop" else "Hear what you said",
                onClick = { if (isPlaying) actions.stopPlaying() else actions.play(capsule.id) },
                icon = if (isPlaying) R.drawable.ic_stop else R.drawable.ic_play,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    content.claims.forEachIndexed { index, claim ->
        val result = capsule.results[index] ?: findings.marks[index]
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(claim.describe(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            MarkBadge(
                result?.mark?.label ?: if (findings.isLoading) "Checking…" else "Not checked",
                isRight = when (result?.mark) {
                    Mark.RIGHT -> true
                    Mark.WRONG -> false
                    else -> null
                },
            )
        }
        val sealed = claim.metric.of(content.numbers)
        Text(
            when {
                result?.value != null && sealed != null ->
                    "${claim.metric.format(sealed)} ${if (capsule.isSample) "on ${formatDate(content.numbers.time)}" else "when sealed"}, ${claim.metric.format(result.value)} on ${formatTime(result.valueTime ?: claim.dueAt)}"
                result?.mark == Mark.CANT_CHECK -> "CoinGecko has no number for ${formatTime(claim.dueAt)}"
                else -> "On ${formatTime(claim.dueAt)}"
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    HorizontalDivider()
    Text("Then and now", style = MaterialTheme.typography.titleLarge)
    findings.error?.let {
        Text(it, color = MaterialTheme.colorScheme.error)
        InkButton("Try again", onClick = { actions.check(capsule.id) })
    }
    if (findings.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
    findings.now?.let { now ->
        ThenAndNow(content.numbers, now)
        Text(
            "${if (capsule.isSample) "Then is" else "Sealed with numbers from"} ${formatTime(content.numbers.time)}. Now is ${formatTime(now.time)}. Volume is a 7-day average.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Every number when the capsule was sealed, and today. */
@Composable
private fun ThenAndNow(sealed: TokenNumbers, now: TokenNumbers) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    // With large text there is no room for three columns, so each label gets its own line.
    val isLarge = LocalDensity.current.fontScale > 1.3f
    Letter(spacing = 12.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!isLarge) Spacer(Modifier.weight(1f))
            Text("Then", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text("Now", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        }
        Metric.entries.forEach { metric ->
            val then = metric.of(sealed)
            val today = metric.of(now)
            if (then == null && today == null) return@forEach
            HorizontalDivider()
            if (isLarge) Text(metric.label, color = muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isLarge) Text(metric.label, Modifier.weight(1f), color = muted)
                Text(then?.let(metric::format) ?: "No data", Modifier.weight(1f))
                Column(Modifier.weight(1f)) {
                    Text(today?.let(metric::format) ?: "No data", fontWeight = FontWeight.SemiBold)
                    if (then != null && today != null) Text(formatChange(then, today), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** The shape of the draft's recording, or that of capsule [id]. It fills while it plays. */
@Composable
internal fun Recording(id: String?, isPlaying: Boolean, actions: CapsuleViewModel, version: Any? = null) {
    val levels by produceState(emptyList<Float>(), id, version) { value = actions.shape(id, RECORDING_BARS) }
    var done by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            done = actions.playProgress
            delay(50)
        }
        done = 1f
    }
    Waveform(levels, Modifier.fillMaxWidth().height(64.dp), places = RECORDING_BARS, done = done)
}

internal const val RECORDING_BARS = 60

@Composable
private fun SealProofLine(capsule: Capsule, check: SealCheck?) {
    val links = LocalUriHandler.current
    HorizontalDivider()
    Text(
        capsule.sealedAt?.let { "Sealed ${formatTime(it)} on Solana devnet" } ?: "Waiting for Solana devnet to confirm the seal",
        style = MaterialTheme.typography.titleMedium,
    )
    Text("Signed by ${shortAddress(capsule.content.owner)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
    check?.let { Text(it.label, color = if (it == SealCheck.CHANGED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
    InkButton("See the seal on Solana Explorer", onClick = { links.openUri("https://explorer.solana.com/tx/${capsule.signature}?cluster=devnet") })
}
