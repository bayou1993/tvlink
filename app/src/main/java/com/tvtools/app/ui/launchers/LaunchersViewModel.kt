package com.tvtools.app.ui.launchers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvtools.app.AppServices
import com.tvtools.app.data.LauncherCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class LaunchersUiState(
    val loading: Boolean = true,
    /** Full component, e.g. `com.pkg/.HomeActivity`. */
    val currentHome: String? = null,
    val currentHomePackage: String? = null,
    val installed: Set<String> = emptySet(),
    val busy: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

class LaunchersViewModel : ViewModel() {

    private val adb = AppServices.adb

    private val _ui = MutableStateFlow(LaunchersUiState())
    val ui: StateFlow<LaunchersUiState> = _ui.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        if (!adb.isConnected) {
            _ui.value = LaunchersUiState(loading = false)
            return
        }
        viewModelScope.launch {
            _ui.value = _ui.value.copy(loading = true, error = null)
            try {
                val packs = LauncherCatalog.recommended.joinToString(" ") {
                    "pm list packages ${it.packageName};"
                }
                // One round trip: resolved home component, then the three known packages.
                val out = adb.exec(
                    "cmd package resolve-activity --brief -a android.intent.action.MAIN " +
                        "-c android.intent.category.HOME 2>/dev/null; " +
                        "echo TVTOOLS_SPLIT; " + packs,
                    timeoutMs = 20_000,
                )
                val head = out.substringBefore("TVTOOLS_SPLIT")
                val component = Regex("""([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)""")
                    .find(head)?.value
                val installed = LauncherCatalog.recommended
                    .filter { out.contains("package:${it.packageName}") }
                    .map { it.packageName }
                    .toSet()
                _ui.value = _ui.value.copy(
                    loading = false,
                    currentHome = component,
                    currentHomePackage = component?.substringBefore('/'),
                    installed = installed,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(
                    loading = false,
                    error = e.message ?: e.javaClass.simpleName,
                )
            }
        }
    }

    /**
     * Opens the TV's home-app picker. This never changes the home itself: operator
     * boxes differ, and a wrong switch can leave the TV with no usable home.
     */
    fun openHomeSettings() {
        if (!adb.isConnected || _ui.value.busy) return
        _ui.value = _ui.value.copy(busy = true, message = null)
        viewModelScope.launch {
            try {
                val first = adb.exec(
                    "am start -a android.settings.HOME_SETTINGS",
                    timeoutMs = 15_000,
                )
                if (first.contains("Error", ignoreCase = true) ||
                    first.contains("does not exist", ignoreCase = true)
                ) {
                    adb.exec("am start -a android.settings.SETTINGS", timeoutMs = 15_000)
                }
                _ui.value = _ui.value.copy(message = "opened")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(message = "failed:${e.message.orEmpty()}")
            } finally {
                _ui.value = _ui.value.copy(busy = false)
            }
        }
    }

    fun clearMessage() {
        _ui.value = _ui.value.copy(message = null)
    }
}
