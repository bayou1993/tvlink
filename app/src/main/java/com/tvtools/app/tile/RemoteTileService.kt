package com.tvtools.app.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.tvtools.app.AppServices
import com.tvtools.app.MainActivity
import com.tvtools.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Quick Settings tile: tap sends HOME to the connected TV (or opens the app). */
class RemoteTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            label = this@RemoteTileService.getString(R.string.remote_tile_title)
            state = if (AppServices.adb.isConnected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val adb = AppServices.adb
        if (adb.isConnected) {
            CoroutineScope(Dispatchers.IO).launch {
                adb.keyEvent(3) // HOME
            }
            qsTile?.apply {
                state = Tile.STATE_ACTIVE
                updateTile()
            }
        } else {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this, 0, intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                startActivityAndCollapse(pending)
            } else {
                startActivityBeforeAndroid14(intent)
            }
        }
    }

    // The PendingIntent overload is only available on Android 14 and later.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun startActivityBeforeAndroid14(intent: Intent) {
        startActivityAndCollapse(intent)
    }
}
