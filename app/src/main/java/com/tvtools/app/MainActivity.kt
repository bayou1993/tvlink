package com.tvtools.app

import kotlinx.coroutines.launch
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.view.Choreographer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.content.IntentCompat
import androidx.core.view.doOnPreDraw
import com.tvtools.app.ui.nav.TvToolsRoot

private const val ACCESS_LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
private const val REQUEST_ACCESS_LOCAL_NETWORK = 3701
// Android 17 is API 37; compileSdk 35 has no Build.VERSION_CODES constant for it.
private const val ANDROID_17_API = 37

class MainActivity : ComponentActivity() {

    private var frameCallback: Choreographer.FrameCallback? = null
    private var lastFrameNanos = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        val processStart = Process.getStartUptimeMillis()
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        AppServices.init(applicationContext)
        if (Build.VERSION.SDK_INT >= ANDROID_17_API &&
            checkSelfPermission(ACCESS_LOCAL_NETWORK_PERMISSION) != PackageManager.PERMISSION_GRANTED
        ) {
            // Android 17 requires this for local-network (mDNS/ADB) traffic. Ask once per
            // install; a denial must not block the UI, and Add by IP stays usable.
            val asked = getSharedPreferences("permissions", MODE_PRIVATE)
            if (!asked.getBoolean("asked_local_network", false)) {
                asked.edit().putBoolean("asked_local_network", true).apply()
                requestPermissions(arrayOf(ACCESS_LOCAL_NETWORK_PERMISSION), REQUEST_ACCESS_LOCAL_NETWORK)
            }
        }
        splash.setKeepOnScreenCondition { !AppServices.settings.loaded.value }
        handleShareIntent(intent)
        enableEdgeToEdge()
        setContent {
            TvToolsRoot()
        }
        recordFirstFrame(processStart)
    }

    /**
     * Lightweight frame-time tracker. A frame slower than ~42 fps counts as jank.
     * This is more portable than JankStats on vendor Android builds and costs only
     * one Choreographer callback while the activity is resumed.
     */
    override fun onResume() {
        super.onResume()
        lastFrameNanos = 0L
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (lastFrameNanos != 0L) {
                    val delta = frameTimeNanos - lastFrameNanos
                    com.tvtools.app.data.Performance.onFrame(delta > 24_000_000L)
                }
                lastFrameNanos = frameTimeNanos
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
        frameCallback = callback
        Choreographer.getInstance().postFrameCallback(callback)
    }

    override fun onPause() {
        frameCallback?.let { Choreographer.getInstance().removeFrameCallback(it) }
        frameCallback = null
        com.tvtools.app.data.Performance.flush(this)
        // Mi TV's adbd serves a single LAN adb connection: yield our slot when
        // backgrounded so the other phone can connect; recovery reconnects on
        // resume because the saved device stays armed.
        AppServices.appScope.launch { AppServices.adb.yieldTransport() }
        super.onPause()
    }

    /** Record process start → first drawn frame, locally and without telemetry. */
    private fun recordFirstFrame(processStart: Long) {
        window.decorView.doOnPreDraw {
            com.tvtools.app.data.Performance.recordStartup(
                this@MainActivity,
                SystemClock.uptimeMillis() - processStart,
            )
            reportFullyDrawn()
        }
    }

    override fun onStop() {
        com.tvtools.app.data.Performance.flush(this)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val extra = try {
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        } catch (_: RuntimeException) {
            null
        }
        val uri = extra?.takeIf { it.scheme == "content" }
            ?: intent.data?.takeIf { it.scheme == "content" } ?: return
        AppServices.pendingShare.value = uri to intent.type
    }
}