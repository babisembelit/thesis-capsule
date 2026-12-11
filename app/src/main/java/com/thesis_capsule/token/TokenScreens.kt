package com.thesis_capsule.token

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.thesis_capsule.server.TokenNumbers
import com.thesis_capsule.server.TokenSummary
import com.thesis_capsule.ui.formatAmount
import com.thesis_capsule.ui.formatPrice
import com.thesis_capsule.ui.formatTime

@Composable
fun SearchScreen(
    state: SearchState,
    onQuery: (String) -> Unit,
    onSelect: (TokenSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQuery,
            label = { Text("Name, symbol or Solana address") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Box(Modifier.fillMaxWidth().height(12.dp), contentAlignment = Alignment.Center) {
            if (state.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.error != null -> Text(state.error, color = MaterialTheme.colorScheme.error)
                state.isDone && state.results.isEmpty() -> Text("CoinGecko has no token with that name or address.")
                else -> LazyColumn {
                    items(state.results, key = { it.id }) { token -> TokenRow(token, onClick = { onSelect(token) }) }
                }
            }
        }
        CoinGeckoCredit(Modifier.padding(vertical = 12.dp))
    }
}

@Composable
private fun TokenRow(token: TokenSummary, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TokenImage(token.image, 40.dp)
        Column(Modifier.weight(1f)) {
            Text(token.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(token.symbol, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        token.rank?.let {
            Text("#$it", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun TokenScreen(state: TokenState, onRetry: () -> Unit, onMake: (TokenNumbers) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier.padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TokenImage(state.token.image, 48.dp)
            Column {
                Text(state.token.name, style = MaterialTheme.typography.headlineSmall)
                Text(state.token.symbol, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            when {
                state.error != null -> {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onRetry) { Text("Try again") }
                }
                state.numbers == null -> CircularProgressIndicator()
                else -> Numbers(state.numbers)
            }
        }
        state.numbers?.let { numbers ->
            Button(onClick = { onMake(numbers) }, modifier = Modifier.fillMaxWidth()) { Text("Make a capsule") }
        }
        CoinGeckoCredit(Modifier.padding(vertical = 12.dp))
    }
}

@Composable
private fun Numbers(numbers: TokenNumbers) {
    Text(formatPrice(numbers.price), style = MaterialTheme.typography.displaySmall)
    Text(
        "Updated ${formatTime(numbers.time)}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(16.dp))
    NumberRow("Market cap", numbers.marketCap)
    NumberRow("Daily volume, 7-day average", numbers.volume7d)
    NumberRow("Pool size on Solana", numbers.poolUsd)
}

@Composable
private fun NumberRow(label: String, value: Double?) {
    HorizontalDivider()
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value?.let(::formatAmount) ?: "No data", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun TokenImage(url: String?, size: Dp) {
    AsyncImage(
        model = url,
        contentDescription = null,
        // The background shows while the picture loads, and for tokens without one.
        modifier = Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@Composable
fun CoinGeckoCredit(modifier: Modifier = Modifier) {
    val links = LocalUriHandler.current
    Text(
        text = "Data by CoinGecko",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.clickable { links.openUri("https://www.coingecko.com") },
    )
}
