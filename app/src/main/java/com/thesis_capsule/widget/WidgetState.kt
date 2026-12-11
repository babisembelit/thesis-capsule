package com.thesis_capsule.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.core.content.edit
import androidx.glance.appwidget.updateAll
import com.thesis_capsule.capsule.Capsule
import com.thesis_capsule.capsule.CapsuleStore
import com.thesis_capsule.server.Server
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull

/** The last CoinGecko price the widget got, and when it is from. */
data class LatestPrice(val tokenId: String, val price: Double, val time: Long)

/** The capsule the widget shows: the one that opens next, or that is ready to open. */
fun List<Capsule>.nextToOpen(): Capsule? = filter { !it.isOpen }.minByOrNull { it.content.opensAt }

/** What the home-screen widget shows besides the capsules themselves. */
class WidgetState(private val context: Context, private val store: CapsuleStore, private val server: Server) {
    private val saved = context.getSharedPreferences("widget", Context.MODE_PRIVATE)

    private val _showClaim = MutableStateFlow(saved.getBoolean("show_claim", true))
    val showClaim = _showClaim.asStateFlow()

    private val _price = MutableStateFlow(
        saved.getString("token", null)?.let { LatestPrice(it, Double.fromBits(saved.getLong("price", 0)), saved.getLong("time", 0)) },
    )
    val price = _price.asStateFlow()

    val isPlaced get() = AppWidgetManager.getInstance(context)
        .getAppWidgetIds(ComponentName(context, CapsuleWidgetReceiver::class.java)).isNotEmpty()

    fun setShowClaim(show: Boolean) {
        saved.edit { putBoolean("show_claim", show) }
        _showClaim.value = show
    }

    /** Keeps the widget in step with the capsules and the setting for as long as the app runs. */
    suspend fun follow() {
        combine(store.capsules.filterNotNull(), showClaim) { capsules, show -> capsules.nextToOpen() to show }
            .distinctUntilChanged()
            .collect {
                if (!isPlaced) return@collect
                CapsuleWidget().updateAll(context)
                WidgetWorker.refreshNow(context)
            }
    }

    suspend fun redraw() {
        if (isPlaced) CapsuleWidget().updateAll(context)
    }

    /** Gets a new price for the capsule on the widget, then redraws it. */
    suspend fun refresh() {
        store.load()
        val capsule = store.capsules.value.orEmpty().nextToOpen()
        try {
            if (capsule != null) {
                val id = capsule.content.numbers.id
                val (price, time) = server.price(id)
                saved.edit { putString("token", id).putLong("price", price.toBits()).putLong("time", time) }
                _price.value = LatestPrice(id, price, time)
            }
        } finally {
            CapsuleWidget().updateAll(context)
        }
    }
}
