package com.thesis_capsule.capsule

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.thesis_capsule.server.TokenNumbers
import com.thesis_capsule.ui.WhenPicker
import com.thesis_capsule.ui.formatTime
import kotlinx.coroutines.delay
import java.time.LocalDateTime

@Composable
fun MakeScreen(
    draft: Draft,
    isPlaying: Boolean,
    actions: CapsuleViewModel,
    onSeal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var addingClaim by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Why ${draft.numbers.symbol}?", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 16.dp))
            VoiceNote(draft, isPlaying, actions)
            OutlinedTextField(
                value = draft.note,
                onValueChange = actions::setNote,
                label = { Text(if (draft.recordingMs == null) "Or type your reason" else "Add a written note (optional)") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            SuggestedClaims(draft, actions)

            Text("When does it open?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
            WhenPicker(draft.opensAt, onChange = actions::setOpensAt, enabled = draft.progress == null)

            Text("What will prove you right?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
            Text(
                "Add at least one claim. CoinGecko's numbers mark it when the capsule opens.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            draft.claims.forEachIndexed { index, claim ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            claim.describe(),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { actions.removeClaim(index) }) { Text("Remove") }
                    }
                }
            }
            OutlinedButton(onClick = { addingClaim = true }, enabled = draft.claims.size < MAX_CLAIMS) { Text("Add a claim") }
        }

        Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            draft.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            draft.progress?.let {
                Text(it)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Text(
                "Only a fingerprint goes on Solana devnet. Your note and voice are saved only on this phone, and are lost if the phone is.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onSeal, enabled = draft.canSeal, modifier = Modifier.fillMaxWidth()) { Text("Seal with your wallet") }
        }
    }

    if (addingClaim) {
        ClaimDialog(draft.numbers, draft.opensAt, start = null, onAdd = actions::addClaim, onDismiss = { addingClaim = false })
    }
}

@Composable
private fun VoiceNote(draft: Draft, isPlaying: Boolean, actions: CapsuleViewModel) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) actions.startRecording() else actions.microphoneDenied()
    }
    val record = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) actions.startRecording() else permission.launch(Manifest.permission.RECORD_AUDIO)
    }

    when {
        draft.isRecording -> {
            var seconds by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) {
                while (true) {
                    delay(1_000)
                    seconds++
                }
            }
            LinearProgressIndicator(progress = { seconds / 30f }, modifier = Modifier.fillMaxWidth())
            Button(onClick = actions::stopRecording) { Text("Stop · ${seconds.coerceAtMost(30)} of 30 seconds") }
        }
        draft.recordingMs != null -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { if (isPlaying) actions.stopPlaying() else actions.play() }) {
                Text(if (isPlaying) "Stop" else "Play · ${(draft.recordingMs + 500) / 1000} s")
            }
            OutlinedButton(onClick = record, enabled = draft.progress == null) { Text("Record again") }
            TextButton(onClick = actions::deleteRecording, enabled = draft.progress == null) { Text("Delete") }
        }
        else -> Button(onClick = record, enabled = draft.progress == null) { Text("Record your reason, up to 30 seconds") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClaimDialog(
    numbers: TokenNumbers,
    opensAt: LocalDateTime,
    /** The claim to change, or null for a new one. */
    start: DraftClaim?,
    onAdd: (DraftClaim) -> Unit,
    onDismiss: () -> Unit,
) {
    val metrics = Metric.entries.filter { it.of(numbers) != null }
    var metric by remember { mutableStateOf(start?.metric ?: metrics.first()) }
    var rule by remember { mutableStateOf(start?.rule ?: Rule.UP) }
    var amountText by remember { mutableStateOf(start?.amount?.toBigDecimal()?.stripTrailingZeros()?.toPlainString().orEmpty()) }

    val amount = amountText.replace(",", "").toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }
    val claim = when {
        !rule.needsPercent && !rule.needsValue -> DraftClaim(metric, rule, null)
        amount == null || (rule == Rule.FALLS && amount > 100) || (rule.needsPercent && amount > 100_000) -> null
        else -> DraftClaim(metric, rule, amount)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        // Shrinks above the keyboard, so the buttons stay in reach.
        modifier = Modifier.imePadding(),
        properties = DialogProperties(decorFitsSystemWindows = false),
        title = { Text(if (start == null) "Add a claim" else "Change the claim") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    metrics.forEach { FilterChip(selected = it == metric, onClick = { metric = it }, label = { Text(it.label) }) }
                }
                Text("Now ${metric.format(metric.of(numbers)!!)} · Data by CoinGecko", color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Rule.entries.forEach {
                        FilterChip(selected = it == rule, onClick = { rule = it; amountText = "" }, label = { Text(it.label) })
                    }
                }
                if (rule.needsPercent || rule.needsValue) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it.take(20) },
                        label = { Text(if (rule.needsPercent) "Percent (100% up = doubles)" else "US dollars") },
                        prefix = { if (rule.needsValue) Text("$") },
                        suffix = { if (rule.needsPercent) Text("%") },
                        isError = amountText.isNotEmpty() && claim == null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                if (claim?.isAlreadyMet(numbers) == true) Text("This is already true today.", color = MaterialTheme.colorScheme.error)
                Text("Checked when the capsule opens, ${formatTime(opensAt.toMillis())}.")
                Text(
                    when (metric) {
                        Metric.VOLUME -> "Compares two 7-day averages: now and at that time."
                        Metric.POOL -> "CoinGecko keeps no past pool sizes, so this is read soon after that time, or when you open the capsule."
                        else -> "Only that moment counts. If it happens earlier and reverses, the claim is wrong."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = claim != null, onClick = { onAdd(claim!!); onDismiss() }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
