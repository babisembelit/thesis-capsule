package com.thesis_capsule.capsule

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thesis_capsule.R
import com.thesis_capsule.server.TokenNumbers
import com.thesis_capsule.ui.InkButton
import com.thesis_capsule.ui.Letter
import com.thesis_capsule.ui.Waveform
import com.thesis_capsule.ui.WaxButton
import com.thesis_capsule.ui.WhenPicker
import com.thesis_capsule.ui.formatDate
import com.thesis_capsule.ui.formatTime
import com.thesis_capsule.ui.theme.capsuleColors
import com.thesis_capsule.voice.MAX_RECORDING_MS
import java.time.LocalDateTime
import kotlinx.coroutines.delay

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
            Text("Why ${draft.numbers.symbol}?", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp))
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
                Letter {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            claim.describe(),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        InkButton("Remove", onClick = { actions.removeClaim(index) })
                    }
                }
            }
            InkButton(
                "Add a claim",
                onClick = { addingClaim = true },
                enabled = draft.claims.size < MAX_CLAIMS,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Only a fingerprint goes on Solana devnet. Your note and voice are saved only on this phone, and are lost if the phone is.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            draft.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            draft.progress?.let {
                Text(it)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            WaxButton("Seal with your wallet", onClick = onSeal, enabled = draft.canSeal, modifier = Modifier.fillMaxWidth())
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

    val to = "To me, on ${formatDate(draft.opensAt.toMillis())}"
    if (draft.recordingMs != null) {
        Letter(spacing = 12.dp) {
            Text(to, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Recording(id = null, isPlaying, actions, version = draft.recordingMs)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InkButton(
                    if (isPlaying) "Stop" else "Play · ${(draft.recordingMs + 500) / 1000} s",
                    onClick = { if (isPlaying) actions.stopPlaying() else actions.play() },
                    icon = if (isPlaying) R.drawable.ic_stop else R.drawable.ic_play,
                )
                InkButton("Record again", onClick = record, enabled = draft.progress == null)
                InkButton("Delete", onClick = actions::deleteRecording, enabled = draft.progress == null)
            }
        }
        return
    }

    // A letter that the voice is written on, with a big wax button over its lower edge.
    val levels by actions.levels.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxWidth()) {
        Letter(Modifier.padding(bottom = WAX_SIZE / 2), spacing = 12.dp) {
            Text(to, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Waveform(
                if (draft.isRecording) levels else emptyList(),
                Modifier.fillMaxWidth().height(96.dp),
                places = MAX_RECORDING_MS / LEVEL_STEP_MS,
            )
            Spacer(Modifier.height(WAX_SIZE / 2 - 12.dp))
        }
        RecordButton(
            isRecording = draft.isRecording,
            level = levels.lastOrNull() ?: 0f,
            enabled = draft.progress == null,
            onClick = if (draft.isRecording) actions::stopRecording else record,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    if (draft.isRecording) {
        var seconds by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(1_000)
                seconds++
            }
        }
        Text(
            "${seconds.coerceAtMost(30)} of 30 seconds",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text("Tap the wax to stop", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    } else {
        Text(
            "Record your reason, up to 30 seconds",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clickable(enabled = draft.progress == null, onClick = record).padding(vertical = 4.dp),
        )
    }
}

private val WAX_SIZE = 112.dp

/** A lump of wax to press. While recording, a ring around it follows the voice. */
@Composable
private fun RecordButton(isRecording: Boolean, level: Float, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val wax = MaterialTheme.capsuleColors.wax
    val ring by animateFloatAsState(if (isRecording) level else 0f, label = "voice")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(WAX_SIZE)
            .drawBehind { if (ring > 0.05f) drawCircle(wax.copy(alpha = 0.25f), radius = size.width / 2 * (0.85f + 0.5f * ring)) }
            .clip(CircleShape)
            .clickable(enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (isRecording) "Stop recording" else "Record your reason" },
    ) {
        Image(painterResource(R.drawable.ic_wax), contentDescription = null, modifier = Modifier.fillMaxSize())
        Icon(
            painterResource(if (isRecording) R.drawable.ic_stop else R.drawable.ic_mic),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(48.dp),
        )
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
                    metrics.forEach { Choice(it.label, isSelected = it == metric, onClick = { metric = it }) }
                }
                Text("Now ${metric.format(metric.of(numbers)!!)} · Data by CoinGecko", color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Rule.entries.forEach {
                        Choice(it.label, isSelected = it == rule, onClick = { rule = it; amountText = "" })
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

/** The tick shows the choice without relying on colour. */
@Composable
private fun Choice(label: String, isSelected: Boolean, onClick: () -> Unit) = FilterChip(
    selected = isSelected,
    onClick = onClick,
    label = { Text(label, color = if (isSelected) Color.Unspecified else MaterialTheme.colorScheme.onSurface) },
    border = FilterChipDefaults.filterChipBorder(enabled = true, selected = isSelected, borderColor = MaterialTheme.colorScheme.outline),
    leadingIcon = if (!isSelected) null else {
        { Icon(painterResource(R.drawable.ic_right), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
    },
)
