package com.tvtools.app.ui.theme

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tvtools.app.ui.theme.DarkMode as DM
import com.tvtools.app.ui.theme.TvSkin as TS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.themeDataStore by preferencesDataStore(name = "tvtools_theme")

private val KEY_SKIN = stringPreferencesKey("skin")
private val KEY_DARK = stringPreferencesKey("dark_mode")

/**
 * 皮肤 × 明暗偏好：DataStore 持久化，进程内以 StateFlow 广播。
 * 顶栏切换器与「共享/设置」页共用同一份状态，切换即时生效并落盘。
 */
object ThemeStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var store: DataStore<Preferences>? = null

    private val _state = MutableStateFlow(ThemeState(TS.LIQUID_GLASS, DM.LIGHT))
    val state: StateFlow<ThemeState> = _state.asStateFlow()

    fun init(context: Context) {
        if (store != null) return
        val ds = context.applicationContext.themeDataStore
        store = ds
        scope.launch {
            ds.data
                .catch { emit(emptyPreferences()) }
                .map { p ->
                    ThemeState(
                        skin = p[KEY_SKIN]?.let { runCatching { TS.valueOf(it) }.getOrNull() } ?: TS.LIQUID_GLASS,
                        dark = p[KEY_DARK]?.let { runCatching { DM.valueOf(it) }.getOrNull() } ?: DM.LIGHT,
                    )
                }
                .collect { _state.value = it }
        }
    }

    suspend fun setSkin(skin: TS) {
        store?.edit { it[KEY_SKIN] = skin.name }
        _state.value = _state.value.copy(skin = skin)
    }

    suspend fun setDark(mode: DM) {
        store?.edit { it[KEY_DARK] = mode.name }
        _state.value = _state.value.copy(dark = mode)
    }

    /** 顶栏皮肤切换：新拟态 ⇄ 液态玻璃。 */
    suspend fun toggleSkin() = setSkin(if (_state.value.skin == TS.NEUMORPHIC) TS.LIQUID_GLASS else TS.NEUMORPHIC)

    /** 顶栏明暗循环：浅色 → 深色 → 跟随系统 → 浅色。 */
    suspend fun cycleDark() {
        val next = when (_state.value.dark) {
            DM.LIGHT -> DM.DARK
            DM.DARK -> DM.SYSTEM
            DM.SYSTEM -> DM.LIGHT
        }
        setDark(next)
    }

    private fun emptyPreferences(): Preferences =
        androidx.datastore.preferences.core.mutablePreferencesOf()
}