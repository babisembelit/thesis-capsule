package com.thesis_capsule.capsule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.thesis_capsule.server.SuggestedClaim
import com.thesis_capsule.server.Suggestions
import com.thesis_capsule.ui.SoftButton
import com.thesis_capsule.ui.formatDate
import java.time.LocalDate

/** Offers to read claims from the user's reason, then shows them to approve one by one. */
@Composable
fun SuggestedClaims(draft: Draft, actions: CapsuleViewModel) {
    var isAsking by remember { mutableStateOf(false) }
    val source = if (draft.recordingMs != null) "recording" else "note"

    when {
        draft.isSuggesting -> {
            Text(if (draft.recordingMs != null) "Listening for claims…" else "Looking for claims…")
            LinearProgressIndicator(Modifier.fillMaxWidth())
            SoftButton("Cancel", onClick = actions::dismissSuggestions)
        }
        draft.suggestions != null -> SuggestionsCard(draft, draft.suggestions, actions)
        draft.hasReason && !draft.isRecording -> SoftButton(
            "Find claims in my $source",
            onClick = { if (actions.mayUseAi.value) actions.suggestClaims() else isAsking = true },
            enabled = draft.progress == null,
            minHeight = 56.dp,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (isAsking) {
        AlertDialog(
            onDismissRequest = { isAsking = false },
            title = { Text("Send your $source to AI?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Your $source goes to our server, where Cloudflare's AI turns it into suggested claims. No copy is kept.")
                    Text("You approve every claim. If you agree, we won't ask again. You can change this on the Wallet page.")
                    Text("You can also add claims yourself without AI.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    isAsking = false
                    actions.setMayUseAi(true)
                    actions.suggestClaims()
                }) { Text("Agree and send") }
            },
            dismissButton = { TextButton(onClick = { isAsking = false }) { Text("Not now") } },
        )
    }
}

@Composable
private fun SuggestionsCard(draft: Draft, suggestions: Suggestions, actions: CapsuleViewModel) {
    var changing by remember { mutableStateOf<SuggestedClaim?>(null) }
    val enabled = draft.progress == null
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceBright) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (suggestions.transcript.isEmpty()) {
                Text("We heard no words. Please record again, or type your reason.")
            } else {
                if (draft.recordingMs != null) Text("We heard: “${suggestions.transcript}”", color = muted)
                if (suggestions.claims.isEmpty() && draft.claims.isEmpty()) {
                    Text("We found no claim that CoinGecko's numbers can check. You can add one below.")
                }
            }

            suggestions.claims.forEach { suggestion ->
                val claim = DraftClaim(suggestion.metric, suggestion.rule, suggestion.amount)
                val hasNumber = claim.metric.of(draft.numbers) != null
                Column {
                    Text(claim.describe(), style = MaterialTheme.typography.titleMedium)
                    suggestion.quote?.let { Text("You said: “$it”", style = MaterialTheme.typography.bodySmall, color = muted) }
                    when {
                        !hasNumber -> Text("CoinGecko has no ${claim.metric.label.lowercase()} for this token.", color = MaterialTheme.colorScheme.error)
                        claim.isAlreadyMet(draft.numbers) -> Text("This is already true today.", color = MaterialTheme.colorScheme.error)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        val canAdd = enabled && draft.claims.size < MAX_CLAIMS
                        if (hasNumber) {
                            Button(onClick = { actions.decide(suggestion, claim) }, enabled = canAdd, modifier = Modifier.heightIn(min = 48.dp)) { Text("Add") }
                            SoftButton("Change", onClick = { changing = suggestion }, enabled = canAdd)
                        }
                        SoftButton("Skip", onClick = { actions.decide(suggestion, null) }, enabled = enabled)
                    }
                }
            }

            suggestions.date?.let(LocalDate::parse)?.takeIf { it != draft.opensAt.toLocalDate() }?.let { date ->
                val time = date.atTime(draft.opensAt.toLocalTime())
                Text("You said ${formatDate(time.toMillis())}. Open the capsule then?")
                SoftButton("Use this date", onClick = { actions.setOpensAt(time) }, enabled = enabled)
            }

            if (suggestions.skipped.isNotEmpty()) {
                Text(
                    "CoinGecko's numbers can't check: ${suggestions.skipped.joinToString { "“$it”" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            }
            SoftButton("Close", onClick = actions::dismissSuggestions, enabled = enabled)
        }
    }

    changing?.let { suggestion ->
        ClaimDialog(
            draft.numbers,
            draft.opensAt,
            start = DraftClaim(suggestion.metric, suggestion.rule, suggestion.amount),
            onAdd = { actions.decide(suggestion, it) },
            onDismiss = { changing = null },
        )
    }
}
