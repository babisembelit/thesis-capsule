package com.thesis_capsule.capsule

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.thesis_capsule.token.CoinGeckoCredit
import com.thesis_capsule.token.TokenImage
import com.thesis_capsule.ui.formatChange
import com.thesis_capsule.ui.formatDate
import com.thesis_capsule.ui.formatTime
import com.thesis_capsule.ui.formatTimeLeft
import com.thesis_capsule.ui.rememberNow
import com.thesis_capsule.ui.shortAddress
import kotlin.math.roundToInt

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
                item { Text("Say why you're buying a token, seal it, and let CoinGecko's numbers tell you later if you were right.") }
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
        Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            draftSymbol?.let {
                OutlinedButton(onClick = onContinue, modifier = Modifier.fillMaxWidth()) { Text("Finish your $it capsule") }
            }
            Button(onClick = onNew, modifier = Modifier.fillMaxWidth()) { Text("New capsule") }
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

/** The marks of an open capsule in words, such as "1 right, 1 wrong". */
private fun Capsule.marksText(): String? = results.values.groupingBy { it.mark }.eachCount()
    .takeIf { isOpen && it.isNotEmpty() }
    ?.let { counts -> listOf(Mark.RIGHT, Mark.WRONG).filter { it in counts }.joinToString { "${counts[it]} ${it.label.lowercase()}" } }

@Composable
private fun CapsuleCard(capsule: Capsule, now: Long, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TokenImage(capsule.content.numbers.image, 40.dp)
            Column(Modifier.weight(1f)) {
                Text(capsule.content.numbers.name, style = MaterialTheme.typography.titleMedium)
                Text(capsule.content.claims.first().describe() + (capsule.content.claims.size - 1).let { if (it > 0) " +$it more" else "" })
                capsule.marksText()?.let { Text(it, fontWeight = FontWeight.Bold) }
                Text(capsule.statusText(now), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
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
            if (capsule.isOpen) OpenCapsule(capsule, findings, isPlaying, actions) else SealedCapsule(capsule, now, actions)
            if (!capsule.isSample) SealProofLine(capsule, findings.takeIf { capsule.isOpen }?.seal)
        }
        CoinGeckoCredit(Modifier.padding(vertical = 12.dp))
    }
}

@Composable
private fun SampleNotice(capsule: Capsule) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("This is a sample", style = MaterialTheme.typography.titleMedium)
            Text(
                "We wrote it later as an example, and it was never sealed on Solana. The numbers are CoinGecko's real ones " +
                    "from ${formatDate(capsule.content.createdAt)} to ${formatDate(capsule.content.opensAt)}.",
            )
        }
    }
}

@Composable
private fun SealedCapsule(capsule: Capsule, now: Long, actions: CapsuleViewModel) {
    var confirming by remember { mutableStateOf(false) }
    Text(
        if (capsule.content.audioSha256 != null) "Your recording and the numbers stay closed until it opens." else "The note and the numbers stay closed until it opens.",
    )
    capsule.content.claims.forEach { claim ->
        HorizontalDivider()
        Text(claim.describe(), style = MaterialTheme.typography.titleMedium)
        Text("On ${formatTime(claim.dueAt)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (now >= capsule.content.opensAt) {
        Button(onClick = { actions.open(capsule.id) }, modifier = Modifier.fillMaxWidth()) { Text("Open capsule") }
    } else {
        ReminderLine()
        OutlinedButton(onClick = { confirming = true }) { Text("Open early") }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Open it early?") },
            text = { Text("It will always be marked \"opened early\". Claims that aren't due yet stay unmarked until their date.") },
            confirmButton = { TextButton(onClick = { confirming = false; actions.open(capsule.id) }) { Text("Open early") } },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Keep it sealed") } },
        )
    }
}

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
            Button(onClick = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Remind me when it opens") }
        else -> {
            Text("Notifications are off for this app, so no reminder will come.")
            OutlinedButton(
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                },
            ) { Text("Open notification settings") }
        }
    }
}

@Composable
private fun OpenCapsule(capsule: Capsule, findings: Findings, isPlaying: Boolean, actions: CapsuleViewModel) {
    val content = capsule.content
    if (content.audioSha256 != null) {
        Button(onClick = { if (isPlaying) actions.stopPlaying() else actions.play(capsule.id) }) {
            Text(if (isPlaying) "Stop" else "Hear what you said")
        }
    }
    if (content.note.isNotEmpty()) Text("“${content.note}”", style = MaterialTheme.typography.titleMedium)

    content.claims.forEachIndexed { index, claim ->
        val result = capsule.results[index] ?: findings.marks[index]
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(claim.describe(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(
                result?.mark?.label ?: if (findings.isLoading) "Checking…" else "Not checked",
                fontWeight = FontWeight.Bold,
                color = when (result?.mark) {
                    Mark.RIGHT -> MaterialTheme.colorScheme.primary
                    Mark.WRONG -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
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
        OutlinedButton(onClick = { actions.check(capsule.id) }) { Text("Try again") }
    }
    if (findings.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
    findings.now?.let { now ->
        Metric.entries.forEach { metric ->
            val then = metric.of(content.numbers)
            val today = metric.of(now)
            if (then == null && today == null) return@forEach
            Row(Modifier.fillMaxWidth()) {
                Text(metric.label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(then?.let(metric::format) ?: "No data", Modifier.weight(1f))
                Column(Modifier.weight(1f)) {
                    Text(today?.let(metric::format) ?: "No data")
                    if (then != null && today != null) Text(formatChange(then, today), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text(
            "${if (capsule.isSample) "Then is" else "Sealed with numbers from"} ${formatTime(content.numbers.time)}. Now is ${formatTime(now.time)}. Volume is a 7-day average.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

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
    TextButton(onClick = { links.openUri("https://explorer.solana.com/tx/${capsule.signature}?cluster=devnet") }) {
        Text("See the seal on Solana Explorer")
    }
}
