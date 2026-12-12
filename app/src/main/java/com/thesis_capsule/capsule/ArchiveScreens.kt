package com.thesis_capsule.capsule

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.thesis_capsule.token.CoinGeckoCredit
import com.thesis_capsule.ui.GroupTitle
import com.thesis_capsule.ui.formatMonth
import com.thesis_capsule.ui.rememberNow

/** Every capsule still waiting: sealed ones, and ones opened early whose claims aren't due yet. */
@Composable
fun WaitingScreen(capsules: List<Capsule>, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val now by rememberNow()
    val waiting = capsules.groups(now).waiting
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp)) {
        if (waiting.isEmpty()) item { Text("Nothing is waiting.", Modifier.padding(16.dp)) }
        itemsIndexed(waiting, key = { _, it -> it.id }) { i, it -> CapsuleRow(it, now, i, waiting.size, onClick = { onOpen(it.id) }) }
    }
}

/** Every finished capsule, newest first and by month, with a filter for how they ended. */
@Composable
fun ArchiveScreen(capsules: List<Capsule>, onOpen: (String) -> Unit, onPoints: () -> Unit, modifier: Modifier = Modifier) {
    val now by rememberNow()
    val finished = capsules.groups(now).finished
    val outcomes = finished.associate { it.id to it.ending().outcome }
    var filter by rememberSaveable { mutableStateOf<Outcome?>(null) }
    val shown = finished.filter { filter == null || outcomes[it.id] == filter }
    val months = shown.groupBy { formatMonth(it.finishedAt) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp)) {
        item(key = "score") { ScoreCard(capsules.score(), onClick = onPoints, modifier = Modifier.padding(bottom = 12.dp)) }
        item(key = "filters") {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Filter("All ${finished.size}", filter == null) { filter = null }
                listOf(Outcome.RIGHT to "Right", Outcome.WRONG to "Wrong", Outcome.MIXED to "Mixed").forEach { (outcome, label) ->
                    Filter("$label ${outcomes.values.count { it == outcome }}", filter == outcome) { filter = outcome }
                }
            }
        }
        if (shown.isEmpty()) item(key = "none") { Text("No capsules here yet.", Modifier.padding(16.dp)) }
        months.forEach { (month, list) ->
            item(key = month) { GroupTitle(month) }
            itemsIndexed(list, key = { _, it -> it.id }) { i, it -> CapsuleRow(it, now, i, list.size, onClick = { onOpen(it.id) }) }
        }
        item(key = "credit") { CoinGeckoCredit(Modifier.fillMaxWidth().padding(top = 16.dp).wrapContentWidth(Alignment.CenterHorizontally)) }
    }
}

@Composable
private fun Filter(label: String, isSelected: Boolean, onClick: () -> Unit) = FilterChip(
    selected = isSelected,
    onClick = onClick,
    label = { Text(label, color = if (isSelected) Color.Unspecified else MaterialTheme.colorScheme.onSurface) },
    border = null,
    shape = RoundedCornerShape(if (isSelected) 20.dp else 10.dp),
    colors = FilterChipDefaults.filterChipColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        selectedContainerColor = MaterialTheme.colorScheme.primary,
        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    ),
)
