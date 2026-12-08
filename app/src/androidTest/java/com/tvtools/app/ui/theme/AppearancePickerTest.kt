package com.tvtools.app.ui.theme

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tvtools.app.R
import com.tvtools.app.data.AppSettings
import com.tvtools.app.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppearancePickerTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun onNarrowScreensWithLargeTextPresetsStackAndThemeCanBeSelected() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val selection = mutableStateOf(AppSettings())
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                MaterialTheme {
                    Column(Modifier.width(280.dp).verticalScroll(rememberScrollState())) {
                        AppearancePicker(
                            settings = selection.value,
                            onTheme = { selection.value = selection.value.copy(themeMode = it) },
                            onAccent = { selection.value = selection.value.copy(accent = it) },
                            onPreset = { theme, accent ->
                                selection.value = selection.value.copy(themeMode = theme, accent = accent)
                            },
                        )
                    }
                }
            }
        }

        val forest = composeRule.onNodeWithText(context.getString(R.string.appearance_forest_light))
        val cinema = composeRule.onNodeWithText(context.getString(R.string.appearance_cinema_blue))
        forest.performScrollTo().assertIsDisplayed()
        cinema.assertIsDisplayed()
        assertTrue(forest.fetchSemanticsNode().boundsInRoot.bottom <= cinema.fetchSemanticsNode().boundsInRoot.top)

        composeRule.onNodeWithText(context.getString(R.string.welcome_theme)).performScrollTo().performClick()
        composeRule.onNodeWithText(context.getString(R.string.dark)).performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(ThemeMode.DARK, selection.value.themeMode) }
    }
}
