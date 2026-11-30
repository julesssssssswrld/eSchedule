package com.eschedule.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.util.Log
import com.eschedule.app.data.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class EScheduleApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        container.startNotificationSync()
    }
}

/** The app's single [AppContainer], reachable from any context (receivers, widgets). */
val Context.appContainer: AppContainer
    get() = (applicationContext as EScheduleApp).container

/**
 * Runs [block] off the main thread and keeps the broadcast — and so the process — alive until it
 * is done. Without this the system may kill the process as soon as onReceive returns, dropping
 * work like planning the next alarm. A receiver gets about 10 seconds, so [block] is cut off at 8.
 */
fun BroadcastReceiver.runAsync(tag: String, block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.Default).launch {
        try {
            withTimeout(8_000) { block() }
        } catch (e: Throwable) {
            Log.e(tag, "Background work failed", e)
        } finally {
            pending.finish()
        }
    }
}
