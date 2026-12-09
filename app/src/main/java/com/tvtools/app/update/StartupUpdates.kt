package com.tvtools.app.update

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The Activity may be recreated, so one startup check and its result live in the app process. */
internal object StartupUpdates {
    private val lookup = StartupUpdateCheck(CoroutineScope(SupervisorJob() + Dispatchers.Default))
    val candidate = lookup.candidate
    val offer = lookup.offer

    fun start(context: Context) {
        val updater = AppUpdater(context)
        if (updater.isSupported) lookup.start(updater::checkForUpdate)
    }

    fun inFlightCheck(): Deferred<Result<AppUpdate?>>? = lookup.inFlightCheck()

    fun dismiss() = lookup.dismiss()
}

internal class StartupUpdateCheck(private val scope: CoroutineScope) {
    private val foundUpdate = MutableStateFlow<AppUpdate?>(null)
    val candidate = foundUpdate.asStateFlow()
    private val updateOffer = MutableStateFlow<AppUpdate?>(null)
    val offer = updateOffer.asStateFlow()

    @Volatile private var task: Deferred<Result<AppUpdate?>>? = null
    private var dismissed = false

    @Synchronized
    fun start(query: suspend () -> AppUpdate?) {
        if (task != null) return
        task = scope.async {
            try {
                val update = query()
                synchronized(this@StartupUpdateCheck) {
                    foundUpdate.value = update
                    if (!dismissed) updateOffer.value = update
                }
                Result.success(update)
            } catch (error: UpdateFailure) {
                // Startup stays quiet. A manual check awaiting this request can still show its error.
                Result.failure(error)
            }
        }
    }

    fun inFlightCheck(): Deferred<Result<AppUpdate?>>? = task?.takeIf { it.isActive }

    @Synchronized
    fun dismiss() {
        dismissed = true
        updateOffer.value = null
    }
}
