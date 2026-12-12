package com.thesis_capsule

import com.thesis_capsule.capsule.PointsRow
import com.thesis_capsule.capsule.Score
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.rememberAsyncImagePainter
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.thesis_capsule.ui.GroupRow
import com.thesis_capsule.ui.GroupTitle
import com.thesis_capsule.ui.SoftButton
import com.thesis_capsule.wallet.WalletApp
import com.thesis_capsule.widget.CapsuleWidgetReceiver
import com.thesis_capsule.widget.WidgetState
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    address: String?,
    error: String?,
    otherWallets: () -> List<WalletApp>,
    onConnect: (WalletApp?) -> Unit,
    onDisconnect: () -> Unit,
    mayUseAi: Boolean,
    onMayUseAi: (Boolean) -> Unit,
    widget: WidgetState,
    score: Score,
    onPoints: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val showClaim by widget.showClaim.collectAsStateWithLifecycle()

    var choices by remember { mutableStateOf<List<WalletApp>?>(null) }
    choices?.let { wallets ->
        WalletDialog(wallets, onChoose = { choices = null; onConnect(it) }, onDismiss = { choices = null })
    }

    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        GroupTitle("Points and title")
        PointsRow(score, onClick = onPoints)

        GroupTitle("Wallet")
        GroupRow(0, 1) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (address != null) Text(address, style = MaterialTheme.typography.titleMedium)
                Text("It signs your seals on Solana devnet. Our server pays the fee, so it can be empty.")
                Text("Your capsules are saved on this phone. Disconnecting doesn't hide or delete them.", color = muted)
                if (address != null) SoftButton("Disconnect", onClick = onDisconnect)
            }
        }
        if (address == null) {
            // The library's button has a fixed size and loses its last word when the text is very large.
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) {
                Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SeekerConnectButton(onClick = { onConnect(null) })
                    // The same size and shape as the button above, which the library draws.
                    OutlinedButton(
                        onClick = { choices = otherWallets() },
                        modifier = Modifier.widthIn(max = 368.dp).fillMaxWidth().height(56.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurface),
                    ) { Text("Use another wallet", fontSize = 20.sp, fontWeight = FontWeight.Medium) }
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }

        GroupTitle("Home-screen widget")
        GroupRow(0, 2) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Shows the capsule that opens next. Its price updates about every 2 hours.")
                SoftButton(
                    "Add to home screen",
                    onClick = { scope.launch { GlanceAppWidgetManager(context).requestPinGlanceAppWidget(CapsuleWidgetReceiver::class.java) } },
                )
            }
        }
        Setting(1, 2, "Show my claim", "Others can see your home screen. Turn this off to hide what you claimed.", showClaim, widget::setShowClaim)

        GroupTitle("AI")
        Setting(0, 1, "Find claims with AI", "Sends a recording or note to our server only when you ask for claims. No copy is kept.", mayUseAi, onMayUseAi)

        // Which build this is, so a bug report can name it.
        Text(
            "Thesis Capsule ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})" + if (BuildConfig.DEBUG) ", test build" else "",
            style = MaterialTheme.typography.bodyMedium,
            color = muted,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 32.dp),
        )
    }
}

@Composable
private fun WalletDialog(wallets: List<WalletApp>, onChoose: (WalletApp) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Use another wallet") },
        text = {
            if (wallets.isEmpty()) {
                Text("No other Solana wallet was found on this phone.")
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    wallets.forEach { wallet ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { onChoose(wallet) }.padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(rememberAsyncImagePainter(wallet.icon), contentDescription = null, modifier = Modifier.size(40.dp))
                            Text(wallet.name, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Setting(index: Int, count: Int, title: String, details: String, isOn: Boolean, onChange: (Boolean) -> Unit) {
    GroupRow(index, count, Modifier.toggleable(isOn, role = Role.Switch, onValueChange = onChange)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = isOn, onCheckedChange = null)
    }
}
