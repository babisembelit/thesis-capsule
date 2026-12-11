package com.thesis_capsule

import android.app.Application
import com.thesis_capsule.capsule.CapsuleStore
import com.thesis_capsule.capsule.Marker
import com.thesis_capsule.capsule.Reminders
import com.thesis_capsule.server.Server
import com.thesis_capsule.wallet.Wallet
import com.thesis_capsule.widget.WidgetState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ThesisCapsuleApp : Application() {
    val server by lazy { Server() }
    val store by lazy { CapsuleStore(filesDir.resolve("capsules")) }
    val wallet by lazy { Wallet(this) }
    val marker by lazy { Marker(server, store) }
    val reminders by lazy { Reminders(this, store, server, marker) }
    val widget by lazy { WidgetState(this, store, server) }

    override fun onCreate() {
        super.onCreate()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope.launch { widget.follow() }
        scope.launch { reminders.follow() }
    }
}
