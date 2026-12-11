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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import com.thesis_capsule.ui.GroupRow
import com.thesis_capsule.ui.MainButton
import com.thesis_capsule.ui.SoftButton
import com.thesis_capsule.ui.SoftTextField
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
        SoftTextField(state.query, onQuery, "Name, symbol or Solana address", singleLine = true)
        Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.Center) {
            if (state.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.error != null -> Text(state.error, color = MaterialTheme.colorScheme.error)
                state.isDone && state.results.isEmpty() -> Text("CoinGecko has no token with that name or address.")
                else -> LazyColumn {
                    itemsIndexed(state.results, key = { _, it -> it.id }) { index, token ->
                        TokenRow(token, index, state.results.size, onClick = { onSelect(token) })
                    }
                }
            }
        }
        CoinGeckoCredit()
    }
}

@Composable
private fun TokenRow(token: TokenSummary, index: Int, count: Int, onClick: () -> Unit) {
    GroupRow(index, count, onClick = onClick) {
        TokenImage(token.image, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(token.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(token.symbol, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        token.rank?.let {
            Text("#$it", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun TokenScreen(state: TokenState, onRetry: () -> Unit, onMake: (TokenNumbers) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Row(
                modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TokenImage(state.token.image, 56.dp)
                Column {
                    Text(state.token.name, style = MaterialTheme.typography.headlineMedium)
                    Text(state.token.symbol, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            when {
                state.error != null -> {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(12.dp))
                    SoftButton("Try again", onClick = onRetry)
                }
                state.numbers == null -> CircularProgressIndicator()
                else -> Numbers(state.numbers)
            }
        }
        state.numbers?.let { numbers ->
            MainButton("Make a capsule", onClick = { onMake(numbers) }, modifier = Modifier.fillMaxWidth())
        }
        CoinGeckoCredit(Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun Numbers(numbers: TokenNumbers) {
    val rows = listOf(
        "Market cap" to numbers.marketCap,
        "Daily volume, 7-day average" to numbers.volume7d,
        "Pool size on Solana" to numbers.poolUsd,
    )
    Text(formatPrice(numbers.price), style = MaterialTheme.typography.displayLarge)
    Text(
        "Updated ${formatTime(numbers.time)}",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 24.dp),
    )
    rows.forEachIndexed { index, (label, value) ->
        GroupRow(index, rows.size) {
            Text(label, Modifier.weight(1f))
            Text(value?.let(::formatAmount) ?: "No data", style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
fun TokenImage(url: String?, size: Dp) {
    AsyncImage(
        model = url,
        contentDescription = null,
        // The background shows while the picture loads, and for tokens without one.
        modifier = Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}

@Composable
fun CoinGeckoCredit(modifier: Modifier = Modifier) {
    val links = LocalUriHandler.current
    Text(
        text = "Data by CoinGecko",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.clickable { links.openUri("https://www.coingecko.com") }.heightIn(min = 48.dp).wrapContentHeight(),
    )
}
