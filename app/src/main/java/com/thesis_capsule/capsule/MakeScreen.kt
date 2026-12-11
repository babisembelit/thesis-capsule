package com.thesis_capsule.capsule

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.ripple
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import com.thesis_capsule.ui.GroupRow
import com.thesis_capsule.ui.GroupTitle
import com.thesis_capsule.ui.MainButton
import com.thesis_capsule.ui.QuietButton
import com.thesis_capsule.ui.SoftButton
import com.thesis_capsule.ui.SoftFieldShape
import com.thesis_capsule.ui.SoftTextField
import com.thesis_capsule.ui.Waveform
import com.thesis_capsule.ui.WhenPicker
import com.thesis_capsule.ui.formatTime
import com.thesis_capsule.ui.softFieldColors
import com.thesis_capsule.ui.waves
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
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(
                "Why ${draft.numbers.symbol}?",
                style = MaterialTheme.typography.displayMedium,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 16.dp),
            )
            VoiceNote(draft, isPlaying, actions)
            Spacer(Modifier.height(16.dp))
            SoftTextField(
                value = draft.note,
                onValueChange = actions::setNote,
                label = if (draft.recordingMs == null) "Or type your reason" else "Add a written note (optional)",
            )
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { SuggestedClaims(draft, actions) }

            GroupTitle("When does it open?")
            WhenPicker(draft.opensAt, onChange = actions::setOpensAt, enabled = draft.progress == null)

            GroupTitle("What will prove you right?")
            Text(
                "Add at least one claim. CoinGecko's numbers mark it when the capsule opens.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            )
            draft.claims.forEachIndexed { index, claim ->
                GroupRow(index, draft.claims.size) {
                    Text(claim.describe(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    SoftButton("Remove", onClick = { actions.removeClaim(index) })
                }
            }
            SoftButton(
                "Add a claim",
                onClick = { addingClaim = true },
                enabled = draft.claims.size < MAX_CLAIMS,
                icon = R.drawable.ic_add,
                minHeight = 56.dp,
                modifier = Modifier.fillMaxWidth().padding(top = if (draft.claims.isEmpty()) 0.dp else 12.dp),
            )
            Text(
                "Only a fingerprint goes on Solana devnet. Your note and voice are saved only on this phone, and are lost if the phone is.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }

        Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            draft.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            draft.progress?.let {
                Text(it)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            MainButton("Seal with your wallet", onClick = onSeal, enabled = draft.canSeal, modifier = Modifier.fillMaxWidth())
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

    val isRecorded = draft.recordingMs != null
    val levels by actions.levels.collectAsStateWithLifecycle()
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth().animateContentSize(spring(0.8f, Spring.StiffnessMediumLow)),
    ) {
        if (isRecorded) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Recording(id = null, isPlaying, actions, version = draft.recordingMs)
                MainButton(
                    if (isPlaying) "Stop" else "Play · ${(draft.recordingMs!! + 500) / 1000} s",
                    onClick = { if (isPlaying) actions.stopPlaying() else actions.play() },
                    icon = if (isPlaying) R.drawable.ic_stop else R.drawable.ic_play,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuietButton("Record again", onClick = record, enabled = draft.progress == null)
                    QuietButton("Delete", onClick = actions::deleteRecording, enabled = draft.progress == null)
                }
            }
        } else {
            Column(
                Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RecordButton(
                    isRecording = draft.isRecording,
                    level = levels.lastOrNull() ?: 0f,
                    enabled = draft.progress == null,
                    onClick = if (draft.isRecording) actions::stopRecording else record,
                )
                if (draft.isRecording) {
                    var seconds by remember { mutableIntStateOf(0) }
                    LaunchedEffect(Unit) {
                        while (true) {
                            delay(1_000)
                            seconds++
                        }
                    }
                    Text("${seconds.coerceAtMost(30)} of 30 seconds", style = MaterialTheme.typography.titleLarge)
                    Waveform(levels, Modifier.fillMaxWidth().height(40.dp), places = MAX_RECORDING_MS / LEVEL_STEP_MS)
                    Text("Tap to stop")
                } else {
                    Text("Record your reason, up to 30 seconds", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** The biggest button in the app. While recording, it turns and its waves follow the voice. */
@Composable
private fun RecordButton(isRecording: Boolean, level: Float, enabled: Boolean, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val isPressed by touches.collectIsPressedAsState()
    val depth by animateFloatAsState(if (isRecording) 0.04f + 0.1f * level else 0.05f, spring(0.5f, Spring.StiffnessLow), label = "waves")
    val scale by animateFloatAsState(if (isPressed) 0.9f else 1f, spring(0.45f, Spring.StiffnessMedium), label = "press")
    val turn = remember { Animatable(0f) }
    LaunchedEffect(isRecording) {
        if (isRecording) turn.animateTo(turn.value + 360 * 4, tween(40_000, easing = LinearEasing))
    }
    val color = MaterialTheme.colorScheme.primary
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(168.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .waves(color, depth = { depth }, turn = { turn.value })
            .clip(CircleShape)
            .clickable(touches, ripple(), enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (isRecording) "Stop recording" else "Record your reason" },
    ) {
        Icon(
            painterResource(if (isRecording) R.drawable.ic_stop else R.drawable.ic_mic),
            contentDescription = null,
            tint = contentColorFor(color),
            modifier = Modifier.size(64.dp),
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
                    TextField(
                        value = amountText,
                        onValueChange = { amountText = it.take(20) },
                        label = { Text(if (rule.needsPercent) "Percent (100% up = doubles)" else "US dollars") },
                        prefix = { if (rule.needsValue) Text("$") },
                        suffix = { if (rule.needsPercent) Text("%") },
                        isError = amountText.isNotEmpty() && claim == null,
                        singleLine = true,
                        shape = SoftFieldShape,
                        colors = softFieldColors(),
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
    border = null,
    shape = RoundedCornerShape(if (isSelected) 20.dp else 10.dp),
    colors = FilterChipDefaults.filterChipColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        selectedContainerColor = MaterialTheme.colorScheme.primary,
        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
    ),
    leadingIcon = if (!isSelected) null else {
        { Icon(painterResource(R.drawable.ic_right), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
    },
)
