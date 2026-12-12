package com.thesis_capsule.capsule

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import com.thesis_capsule.ui.formatDay
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.thesis_capsule.R
import com.thesis_capsule.server.TokenNumbers
import com.thesis_capsule.token.CoinGeckoCredit
import com.thesis_capsule.token.TokenImage
import com.thesis_capsule.ui.BigNumber
import com.thesis_capsule.ui.FloatingSpace
import com.thesis_capsule.ui.GroupRow
import com.thesis_capsule.ui.GroupTitle
import com.thesis_capsule.ui.MainButton
import com.thesis_capsule.ui.MarkIcon
import com.thesis_capsule.ui.SoftButton
import com.thesis_capsule.ui.Waveform
import com.thesis_capsule.ui.WaxSeal
import com.thesis_capsule.ui.formatChange
import com.thesis_capsule.ui.formatDate
import com.thesis_capsule.ui.formatTime
import com.thesis_capsule.ui.pressShape
import com.thesis_capsule.ui.rememberNow
import com.thesis_capsule.ui.shortAddress
import com.thesis_capsule.ui.theme.rightColors
import com.thesis_capsule.ui.timeLeftParts
import com.thesis_capsule.widget.nextToOpen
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
    onSeeWaiting: () -> Unit,
    onSeeArchive: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val now by rememberNow()
    val groups = capsules.orEmpty().groups(now)
    val next = groups.waiting.nextToOpen()
    val waiting = groups.waiting.filter { it != next }
    val finished = groups.finished
    Box(modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = FloatingSpace)) {
            if (capsules?.isEmpty() == true) {
                item {
                    Text(
                        "Say why you're buying a token, seal it, and let CoinGecko's numbers tell you later if you were right.",
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(top = 12.dp, bottom = 12.dp),
                    )
                }
            }
            next?.let { item(key = it.id) { NextCapsule(it, now, onClick = { onOpen(it.id) }) } }
            draftSymbol?.let {
                item(key = "draft") {
                    SoftButton("Finish your $it capsule", onClick = onContinue, minHeight = 56.dp, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                }
            }
            // A long list stays short here: the rest is a tap away.
            val someWaiting = waiting.take(HOME_WAITING)
            if (waiting.isNotEmpty()) item(key = "waiting") { GroupTitle("Waiting", count = waiting.size) }
            itemsIndexed(someWaiting, key = { _, it -> it.id }) { i, it -> CapsuleRow(it, now, i, someWaiting.size, onClick = { onOpen(it.id) }) }
            if (waiting.size > HOME_WAITING) item(key = "all waiting") { SeeAll("See all ${groups.waiting.size} waiting", onSeeWaiting) } // Counts the one in the big card too.
            val someFinished = finished.take(HOME_FINISHED)
            if (finished.isNotEmpty()) item(key = "archive") { Column { GroupTitle("Archive", count = finished.size); RecordText(finished.record(), finished.size) } }
            itemsIndexed(someFinished, key = { _, it -> it.id }) { i, it -> CapsuleRow(it, now, i, someFinished.size, onClick = { onOpen(it.id) }) }
            if (finished.size > HOME_FINISHED) item(key = "all finished") { SeeAll("See all ${finished.size} in the archive", onSeeArchive) }
            if (capsules != null) {
                item(key = sample.id) {
                    Column {
                        GroupTitle("See how a capsule opens")
                        CapsuleRow(sample, now, 0, 1, onClick = { onOpen(sample.id) })
                    }
                }
            }
            // The token pictures, numbers and marks above come from CoinGecko.
            if (capsules != null) {
                item(key = "credit") { CoinGeckoCredit(Modifier.fillMaxWidth().padding(top = 8.dp).wrapContentWidth(Alignment.CenterHorizontally)) }
            }
        }
        ExtendedFloatingActionButton(
            onClick = onNew,
            containerColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).height(72.dp),
            shape = RoundedCornerShape(24.dp),
        ) {
            Icon(painterResource(R.drawable.ic_mic), contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Text("New capsule", style = MaterialTheme.typography.titleMedium)
        }
    }
}

private const val HOME_WAITING = 5
private const val HOME_FINISHED = 3

@Composable
internal fun SeeAll(text: String, onClick: () -> Unit) =
    SoftButton(text, onClick = onClick, minHeight = 48.dp, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))

/** How often the claims in finished capsules came true. */
@Composable
internal fun RecordText(record: Record, capsules: Int) {
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (record.marked > 0) Text("${(100.0 * record.right / record.marked).roundToInt()}%", style = MaterialTheme.typography.displayMedium)
        Column {
            Text(
                if (record.marked == 0) "None of your claims is marked yet." else "${record.right} of ${record.marked} claims came true",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                "In $capsules finished ${if (capsules == 1) "capsule" else "capsules"}" +
                    if (record.unmarked > 0) ", ${record.unmarked} can't be checked" else "",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun Capsule.claimText() = content.claims.first().describe() + (content.claims.size - 1).let { if (it > 0) " +$it more" else "" }

/** The capsule that opens next, with the time left as the biggest thing on the screen. */
@Composable
private fun NextCapsule(capsule: Capsule, now: Long, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = pressShape(touches, round = 32.dp, pressed = 20.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        interactionSource = touches,
    ) {
        Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                TokenImage(capsule.content.numbers.image, 40.dp)
                Text(capsule.content.numbers.name, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 12.dp))
                Text(capsule.claimText(), style = MaterialTheme.typography.bodyLarge)
                Text(capsule.statusText(now), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            }
            val (value, unit) = timeLeftParts(now, capsule.content.opensAt)
            BigNumber(value, unit, 136.dp)
        }
    }
}

/** A capsule in a list: the time left while it waits, how it ended once it's finished. */
@Composable
internal fun CapsuleRow(capsule: Capsule, now: Long, index: Int, count: Int, onClick: () -> Unit) {
    val isReady = !capsule.isOpen && now >= capsule.content.opensAt
    val ending = capsule.takeIf { it.isFinished(now) }?.ending()
    GroupRow(index, count, onClick = onClick) {
        TokenImage(capsule.content.numbers.image, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(capsule.content.numbers.name, style = MaterialTheme.typography.titleMedium)
            Text(capsule.claimText(), style = MaterialTheme.typography.bodyMedium)
            ending?.text(capsule.content.claims.size)?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
            Text(
                if (ending != null && !capsule.isSample) capsule.finishedText(ending) else capsule.statusText(now),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isReady) FontWeight.SemiBold else null,
                color = if (isReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when {
            ending != null -> ResultIcon(ending)
            // Opened early: what's left to wait for is the claims.
            capsule.isOpen -> TimeBadge(timeLeftParts(now, capsule.lastDueAt), 60.dp, MaterialTheme.colorScheme.secondaryContainer)
            else -> TimeBadge(
                timeLeftParts(now, capsule.content.opensAt),
                60.dp,
                if (isReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
            )
        }
    }
}

@Composable
private fun TimeBadge(parts: Pair<String, String>, size: androidx.compose.ui.unit.Dp, color: androidx.compose.ui.graphics.Color) =
    BigNumber(parts.first, parts.second, size, color = color)

/** The words beside the icon. Only a mixed or unchecked ending needs them; one claim says it all. */
private fun Ending.text(claims: Int): String? = when (outcome) {
    Outcome.MIXED -> "$right right, $wrong wrong"
    Outcome.CANT_CHECK -> "Can't be checked"
    Outcome.RIGHT -> if (claims > 1 && unchecked == 0) "All $right right" else null
    Outcome.WRONG -> if (claims > 1 && unchecked == 0) "All $wrong wrong" else null
}

private fun Capsule.finishedText(ending: Ending) = "Finished ${formatDay(finishedAt)}" +
    if (ending.unchecked > 0 && ending.outcome != Outcome.CANT_CHECK) " · ${ending.unchecked} can't be checked" else ""

/**
 * How a finished capsule ended: a check when every marked claim came true, a cross when none did, a
 * circle split green and red with "2/3" on it when it's mixed, and a grey dash when nothing could be checked.
 */
@Composable
internal fun ResultIcon(ending: Ending, size: androidx.compose.ui.unit.Dp = 40.dp) {
    val described = Modifier.clearAndSetSemantics {
        contentDescription = when (ending.outcome) {
            Outcome.RIGHT -> "Came true"
            Outcome.WRONG -> "Didn't come true"
            Outcome.MIXED -> "${ending.right} of ${ending.right + ending.wrong} came true"
            Outcome.CANT_CHECK -> "Can't be checked"
        }
    }
    when (ending.outcome) {
        Outcome.RIGHT -> Box(described) { MarkIcon(isRight = true, size = size) }
        Outcome.WRONG -> Box(described) { MarkIcon(isRight = false, size = size) }
        Outcome.MIXED -> {
            val green = MaterialTheme.rightColors.content
            val red = MaterialTheme.colorScheme.onErrorContainer
            val share = ending.right.toFloat() / (ending.right + ending.wrong)
            Box(described.size(size).drawBehind {
                drawCircle(red)
                drawArc(green, startAngle = -90f, sweepAngle = 360f * share, useCenter = true)
            }, contentAlignment = Alignment.Center) {
                Text(
                    "${ending.right}/${ending.right + ending.wrong}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.surface,
                )
            }
        }
        Outcome.CANT_CHECK -> {
            val dash = MaterialTheme.colorScheme.onSurfaceVariant
            Box(described.size(size).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape).drawBehind {
                val width = this.size.width * 0.32f
                val height = this.size.height * 0.08f
                drawRoundRect(
                    dash,
                    topLeft = Offset((this.size.width - width) / 2, (this.size.height - height) / 2),
                    size = Size(width, height),
                    cornerRadius = CornerRadius(height / 2),
                )
            })
        }
    }
}

private fun Capsule.statusText(now: Long): String = when {
    isSample -> if (isOpen) "Sample, opened" else "Sample, ready to open"
    openedEarly && now < lastDueAt -> "Opened early · Claims due ${formatDay(lastDueAt)}"
    openedEarly -> "Opened early, ${formatTime(openedAt!!)}"
    isOpen -> "Opened ${formatTime(openedAt!!)}"
    now >= content.opensAt -> "Ready to open"
    else -> "Opens ${formatTime(content.opensAt)}"
}

@Composable
fun CapsuleScreen(capsule: Capsule, findings: Findings, isPlaying: Boolean, actions: CapsuleViewModel, modifier: Modifier = Modifier) {
    LaunchedEffect(capsule.id) { if (capsule.isOpen) actions.check(capsule.id) }
    val now by rememberNow()
    DisposableEffect(capsule.id) { onDispose { actions.stopPlaying() } }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Row(
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TokenImage(capsule.content.numbers.image, 56.dp)
                Column {
                    Text(capsule.content.numbers.name, style = MaterialTheme.typography.headlineMedium)
                    Text(capsule.statusText(now), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (capsule.isSample) SampleNotice(capsule)
            AnimatedContent(
                targetState = capsule.isOpen,
                transitionSpec = {
                    (fadeIn(tween(350)) + slideInVertically(spring(0.75f, Spring.StiffnessMediumLow)) { it / 10 }) togetherWith fadeOut(tween(150)) using
                    SizeTransform(clip = false) // The open flap stands out above.
                },
                label = "opening",
            ) { isOpen ->
                Column { if (isOpen) OpenCapsule(capsule, findings, isPlaying, actions) else SealedCapsule(capsule, now, actions) }
            }
            if (!capsule.isSample) SealProof(capsule, findings.takeIf { capsule.isOpen }?.seal)
        }
        CoinGeckoCredit(Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun SampleNotice(capsule: Capsule) {
    GroupRow(0, 1, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column {
            Text("This is a sample", style = MaterialTheme.typography.titleMedium)
            Text(
                "We wrote it later as an example, and it was never sealed on Solana. The numbers are CoinGecko's real ones " +
                    "from ${formatDate(capsule.content.createdAt)} to ${formatDate(capsule.content.opensAt)}.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/**
 * A closed envelope with the time left in its wax seal. The seal is pressed on right after sealing. As
 * [opening] goes to 1 it cracks in two, the halves fall, and the envelope opens. A tap anywhere on it
 * does what the button below does.
 */
@Composable
private fun Envelope(opensAt: Long, now: Long, isNew: Boolean, onClick: () -> Unit, opening: () -> Float) {
    val touch = LocalHapticFeedback.current
    var isPressed by rememberSaveable { mutableStateOf(!isNew) }
    val press = remember { Animatable(if (isPressed) 1f else 0f) }
    val squash = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (isPressed) return@LaunchedEffect
        delay(350) // Until the page has arrived.
        press.animateTo(1f, tween(280, easing = FastOutLinearInEasing))
        touch.performHapticFeedback(HapticFeedbackType.LongPress)
        isPressed = true
        squash.snapTo(1f)
        squash.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMediumLow))
    }
    val taps = remember { MutableInteractionSource() }
    val isHeld by taps.collectIsPressedAsState()
    val hold by animateFloatAsState(if (isHeld) 1f else 0f, spring(stiffness = Spring.StiffnessMedium), label = "hold")
    fun part(from: Float, to: Float) = ((opening() - from) / (to - from)).coerceIn(0f, 1f)

    val paper = MaterialTheme.colorScheme.primaryContainer
    val flap = lerp(paper, MaterialTheme.colorScheme.surfaceBright, 0.5f)
    val inside = lerp(paper, MaterialTheme.colorScheme.primary, 0.2f)
    val (value, unit) = timeLeftParts(now, opensAt)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .zIndex(1f) // The halves fall in front of the button below.
            .fillMaxWidth()
            .padding(vertical = 24.dp)
            .height(224.dp)
            // The seal gives way under the finger instead of a ripple. Screen readers use the button.
            .clickable(taps, indication = null, onClick = onClick)
            .clearAndSetSemantics {}
            .drawBehind {
                val corner = 32.dp.toPx()
                drawRoundRect(paper, cornerRadius = CornerRadius(corner))
                val lift = FastOutSlowInEasing.transform(part(0.45f, 0.85f))
                val tip = size.height * 0.52f * (1 - 1.19f * lift)
                val side = corner * 0.3f
                val round = 20.dp.toPx()
                val path = Path().apply {
                    moveTo(corner, 0f)
                    lineTo(size.width - corner, 0f)
                    quadraticTo(size.width - corner * 0.55f, 0f, size.width - side, side * (1 - 2 * lift).coerceAtLeast(0f))
                    lineTo(center.x + round, tip * (1 - 2 * round / size.width))
                    quadraticTo(center.x, tip, center.x - round, tip * (1 - 2 * round / size.width))
                    lineTo(side, side * (1 - 2 * lift).coerceAtLeast(0f))
                    quadraticTo(corner * 0.55f, 0f, corner, 0f)
                    close()
                }
                drawPath(path, if (tip < 0) inside else flap)
            },
    ) {
        WaxSeal(
            value,
            unit,
            size = 156.dp,
            crack = { FastOutSlowInEasing.transform(part(0f, 0.22f)) },
            fall = { FastOutLinearInEasing.transform(part(0.35f, 0.9f)) },
            modifier = Modifier.graphicsLayer {
                alpha = (press.value * 2).coerceAtMost(1f)
                scaleX = (1.8f - 0.8f * press.value) * (1 - 0.07f * squash.value) * (1 - 0.08f * hold)
                scaleY = scaleX
            },
        )
    }
}

@Composable
private fun SealedCapsule(capsule: Capsule, now: Long, actions: CapsuleViewModel) {
    var confirming by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val touch = LocalHapticFeedback.current
    val opening = remember(capsule.id) { Animatable(0f) }
    var isOpening by remember(capsule.id) { mutableStateOf(false) }
    fun open() {
        if (isOpening) return
        isOpening = true
        scope.launch {
            touch.performHapticFeedback(HapticFeedbackType.LongPress)
            opening.animateTo(0.85f, tween(765, easing = LinearEasing))
            actions.open(capsule.id) // The note arrives while the last bits still fall.
            opening.animateTo(1f, tween(135, easing = LinearEasing))
        }
    }

    val isReady = now >= capsule.content.opensAt
    Envelope(
        capsule.content.opensAt,
        now,
        isNew = !capsule.isSample && now - capsule.content.createdAt < JUST_SEALED_MS,
        onClick = { if (isReady) open() else confirming = true },
        opening = { opening.value },
    )
    if (isReady) MainButton("Open capsule", onClick = ::open, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
    Text(
        if (capsule.content.audioSha256 != null) "Your recording and the numbers stay closed until it opens." else "The note and the numbers stay closed until it opens.",
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )
    GroupTitle("What will prove you right")
    capsule.content.claims.forEachIndexed { index, claim ->
        GroupRow(index, capsule.content.claims.size) {
            Column {
                Text(claim.describe(), style = MaterialTheme.typography.titleMedium)
                Text("On ${formatTime(claim.dueAt)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (!isReady) {
        Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ReminderLine()
            SoftButton("Open early", onClick = { confirming = true }, minHeight = 56.dp, modifier = Modifier.fillMaxWidth())
        }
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

/** A capsule this new came straight from the wallet, so its seal is shown being pressed on. */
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
        isOn -> Text("We'll remind you when it's time.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !wasDenied ->
            MainButton("Remind me when it opens", onClick = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }, modifier = Modifier.fillMaxWidth())
        else -> {
            Text("Notifications are off for this app, so no reminder will come.")
            SoftButton(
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
    if (content.note.isNotEmpty()) {
        Text("“${content.note}”", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(horizontal = 4.dp, vertical = 24.dp))
    }
    if (content.audioSha256 != null) {
        Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Recording(capsule.id, isPlaying, actions)
                MainButton(
                    if (isPlaying) "Stop" else "Hear what you said",
                    onClick = { if (isPlaying) actions.stopPlaying() else actions.play(capsule.id) },
                    icon = if (isPlaying) R.drawable.ic_stop else R.drawable.ic_play,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    GroupTitle("Were you right?")
    content.claims.forEachIndexed { index, claim ->
        val result = capsule.results[index] ?: findings.marks[index]
        val isRight = when (result?.mark) {
            Mark.RIGHT -> true
            Mark.WRONG -> false
            else -> null
        }
        val (color, onColor) = when (isRight) {
            true -> MaterialTheme.rightColors.run { container to this.content }
            false -> MaterialTheme.colorScheme.run { errorContainer to onErrorContainer }
            null -> MaterialTheme.colorScheme.run { surfaceBright to onSurface }
        }
        GroupRow(index, content.claims.size, color = color, contentColor = onColor) {
            isRight?.let { MarkIcon(it) }
            val sealed = claim.metric.of(content.numbers)
            Column {
                Text(result?.mark?.label ?: if (findings.isLoading) "Checking…" else "Not checked", style = MaterialTheme.typography.labelLarge)
                Text(claim.describe(), style = MaterialTheme.typography.titleLarge)
                Text(
                    when {
                        result?.value != null && sealed != null ->
                            "${claim.metric.format(sealed)} ${if (capsule.isSample) "on ${formatDate(content.numbers.time)}" else "when sealed"}, ${claim.metric.format(result.value)} on ${formatTime(result.valueTime ?: claim.dueAt)}"
                        result?.mark == Mark.CANT_CHECK -> "CoinGecko has no number for ${formatTime(claim.dueAt)}"
                        else -> "On ${formatTime(claim.dueAt)}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }

    GroupTitle("Then and now")
    findings.error?.let {
        Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
        SoftButton("Try again", onClick = { actions.check(capsule.id) }, modifier = Modifier.padding(16.dp))
    }
    if (findings.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
    findings.now?.let { now ->
        ThenAndNow(content.numbers, now)
        Text(
            "${if (capsule.isSample) "Then is" else "Sealed with numbers from"} ${formatTime(content.numbers.time)}. Now is ${formatTime(now.time)}. Volume is a 7-day average.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
        )
    }
}

/** Every number when the capsule was sealed, and today. */
@Composable
private fun ThenAndNow(sealed: TokenNumbers, now: TokenNumbers) {
    val metrics = Metric.entries.filter { it.of(sealed) != null || it.of(now) != null }
    metrics.forEachIndexed { index, metric ->
        val then = metric.of(sealed)
        val today = metric.of(now)
        GroupRow(index, metrics.size) {
            Column(Modifier.weight(1f)) {
                Text(metric.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${today?.let(metric::format) ?: "No data"} now", style = MaterialTheme.typography.titleMedium)
                Text("${then?.let(metric::format) ?: "No data"} then", style = MaterialTheme.typography.bodyMedium)
            }
            if (then != null && today != null) Text(formatChange(then, today), style = MaterialTheme.typography.titleLarge)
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
private fun SealProof(capsule: Capsule, check: SealCheck?) {
    val links = LocalUriHandler.current
    GroupTitle("The seal")
    GroupRow(0, 2) {
        Column {
            Text(
                capsule.sealedAt?.let { "Sealed ${formatTime(it)} on Solana devnet" } ?: "Waiting for Solana devnet to confirm the seal",
                style = MaterialTheme.typography.titleMedium,
            )
            Text("Signed by ${shortAddress(capsule.content.owner)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            check?.let { Text(it.label, color = if (it == SealCheck.CHANGED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    GroupRow(1, 2, onClick = { links.openUri("https://explorer.solana.com/tx/${capsule.signature}?cluster=devnet") }) {
        Text("See the seal on Solana Explorer", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Icon(painterResource(R.drawable.ic_next), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}
