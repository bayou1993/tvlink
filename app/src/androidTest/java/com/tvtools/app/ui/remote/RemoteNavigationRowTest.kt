package com.tvtools.app.ui.remote

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tvtools.app.R
import com.tvtools.app.data.RemoteLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RemoteNavigationRowTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun narrowLargeTextLayoutKeepsTheThreeNavigationKeysOnOneRow() {
        val sent = mutableListOf<Int>()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(
                LocalDensity provides Density(density, fontScale = 2f),
                LocalLayoutDirection provides LayoutDirection.Ltr,
            ) {
                Box(Modifier.width(216.dp)) {
                    RemoteNavigationRow(RemoteLayout(columns = 1, navigationKeyHeight = 72)) { sent.add(it) }
                }
            }
        }

        val keys = listOf(R.string.back, R.string.home, R.string.menu).map {
            composeRule.onNodeWithContentDescription(context.getString(it))
        }
        val buttons = keys.map { it.fetchSemanticsNode().boundsInRoot }
        assertTrue(buttons.all { it.top == buttons.first().top && it.bottom == buttons.first().bottom })
        assertTrue(buttons.zipWithNext().all { (first, second) -> first.right < second.left })
        keys.forEach { it.performClick() }
        composeRule.runOnIdle { assertEquals(listOf(KEY_BACK, KEY_HOME, KEY_MENU), sent) }
    }

}
