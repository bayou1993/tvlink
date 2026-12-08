package com.tvtools.app.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Android 17 (API 37) puts LAN traffic behind a runtime permission. Without it the
 * TV never appears in discovery and IP connections fail silently.
 */
object LocalNetworkPermission {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    const val ANDROID_17_API = 37

    fun isRequired(): Boolean = Build.VERSION.SDK_INT >= ANDROID_17_API

    fun isGranted(context: Context): Boolean =
        !isRequired() ||
            context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED
}
