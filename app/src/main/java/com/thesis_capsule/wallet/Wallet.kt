package com.thesis_capsule.wallet

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.activity.ComponentActivity
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerConnectException.Code
import com.solanamobile.seekerconnect.SeekerConnectPresenter
import com.solanamobile.seekerconnect.SeekerLink
import com.solanamobile.seekerconnect.SeekerWallet
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** The message is written for the user. */
class WalletException(message: String, cause: Throwable) : Exception(message, cause)

/** A wallet app on this phone. */
class WalletApp(val packageName: String, val name: String, val icon: Drawable)

/**
 * The user's own wallet, through Mobile Wallet Adapter. It only signs; our server submits.
 * That is the phone's built-in wallet, or any other wallet app that the user picks.
 */
class Wallet(application: Application) {
    val dialogs = SeekerConnectDialogState()
    private val packages = application.packageManager
    private val preferences = application.getSharedPreferences("wallet", Context.MODE_PRIVATE)

    /** The package of the wallet app the user chose, or null for the built-in wallet. Seals open the same one. */
    private var chosen: String?
        get() = preferences.getString(CHOSEN, null)
        set(value) = preferences.edit { putString(CHOSEN, value) }

    private val link = MwaSeekerLink(application)

    /** [MwaSeekerLink], which always prefers the built-in wallet, unless the user wants another one. */
    private val chosenLink = object : SeekerLink<ComponentActivity> by link {
        override suspend fun <T> transact(
            host: ComponentActivity,
            config: SeekerConnectConfig,
            walletUriBase: String?,
            block: suspend (SeekerWallet) -> T,
        ): T =
            if (chosen == null) link.transact(host, config, walletUriBase, block)
            // No wallet handles this address, so the request goes out for any wallet. See [direct].
            else link.transact(host, config.copy(firstConnectWalletBaseUri = "https://none.invalid"), null, block)
    }

    /** The library's cards say "your Seeker Wallet", so they are only for that one. */
    private val presenter = object : SeekerConnectPresenter {
        override fun interactionStarted(cancel: () -> Unit) = if (chosen != null) ({}) else dialogs.interactionStarted(cancel)
        override fun interactionFailed(error: SeekerConnectException) {
            if (chosen == null) dialogs.interactionFailed(error)
        }
    }

    // Replace with your app's own domain and host a Digital Asset Links file there so
    // wallets can verify your app identity: https://docs.solanamobile.com/android-native/using_mobile_wallet_adapter
    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("Thesis Capsule", "https://yourdapp.com", "favicon.ico"),
            chain = "solana:devnet",
        ),
        chosenLink,
        SharedPreferencesAuthorizationCache(application),
        presenter,
    )

    val address: Flow<String?> = seekerConnect.authorization.map { it?.accounts?.firstOrNull()?.address }

    suspend fun restore() = attempt { seekerConnect.restore()?.accounts?.firstOrNull()?.address }

    /** Opens the wallet that was used last, at first the built-in one. */
    suspend fun connect(host: ComponentActivity): String = connect(host, others().find { it.packageName == chosen })

    /** Opens wallet app [other], or the built-in wallet. */
    suspend fun connect(host: ComponentActivity, other: WalletApp?): String = attempt {
        if (seekerConnect.restore() == null) chosen = other?.packageName
        seekerConnect.connect(host).accounts.first().address.also { backInFront(host) }
    }

    /** The wallet apps on this phone, without the built-in one and those that refuse to connect. */
    fun others(): List<WalletApp> {
        val builtIn = packages.resolveActivity(associationIntent("https://connect.solanamobile.com"), PackageManager.MATCH_DEFAULT_ONLY)
        return packages.queryIntentActivities(associationIntent("$WALLET_SCHEME:"), PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo }
            .filter { it.packageName != builtIn?.activityInfo?.packageName && it.packageName != BACKPACK }
            .distinctBy { it.packageName }
            .map { WalletApp(it.packageName, it.applicationInfo.loadLabel(packages).toString(), it.applicationInfo.loadIcon(packages)) }
            .sortedWith(compareBy({ FIRST.indexOf(it.packageName).takeIf { i -> i >= 0 } ?: FIRST.size }, { it.name.lowercase() }))
    }

    /** Sends a request that any wallet may answer only to the one the user chose, so that Android does not ask again. */
    fun direct(intent: Intent) {
        if (intent.scheme == WALLET_SCHEME && intent.`package` == null) intent.setPackage(chosen)
    }

    private fun associationIntent(base: String) =
        Intent(Intent.ACTION_VIEW, "$base/v1/associate/local".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)

    suspend fun sign(host: ComponentActivity, transaction: ByteArray): ByteArray =
        attempt(declined = "This wallet is not connected any more. Nothing was sealed. Seal again to connect it.") {
            seekerConnect.signTransactions(host, listOf(transaction)).single().also { backInFront(host) }
        }

    /**
     * Waits until the app is on screen again after the wallet answered. Android takes away the app's
     * internet a few seconds after another app covers it, so a request sent before that would fail.
     */
    private suspend fun backInFront(host: ComponentActivity) {
        host.lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED || it == Lifecycle.State.DESTROYED }
    }

    suspend fun disconnect() = attempt { seekerConnect.disconnect() }

    private suspend fun <T> attempt(declined: String = "The wallet refused the connection. You may have cancelled, or it may not support Solana devnet.", action: suspend () -> T): T = try {
        action()
    } catch (e: SeekerConnectException) {
        throw WalletException(
            when (e.code) {
                Code.NO_WALLET_FOUND -> "The wallet was not found on this phone."
                Code.AUTHORIZATION_DECLINED -> declined
                Code.REQUEST_DECLINED, Code.CANCELLED -> CANCELLED
                Code.ASSOCIATION_FAILED, Code.SESSION_CLOSED -> "The wallet closed before it finished. Please try again."
                Code.WALLET_ERROR ->
                    // Wallets may leave out signing without sending, but our server has to send, as it pays the fee.
                    if (METHOD_NOT_FOUND in e.message.orEmpty()) {
                        "This wallet cannot sign seals. Nothing was sealed. Please disconnect it and use another wallet."
                    } else {
                        "The wallet reported an error. Please try again."
                    }
            },
            e,
        )
    }

    private companion object {
        const val METHOD_NOT_FOUND = "-32601" // The JSON-RPC code, which the library only gives in its message.
        const val CHOSEN = "chosen"

        /** Listed first, in this order: Jupiter, Solflare. */
        val FIRST = listOf("ag.jup.jupiter.android", "com.solflare.mobile")

        /** Left out: versions 2.84 and 3.3 fail our connection request before the user can approve it. */
        const val BACKPACK = "app.backpack.mobile.standalone"
        const val WALLET_SCHEME = "solana-wallet"
        const val CANCELLED = "You cancelled in the wallet. Nothing was sealed."
    }
}
