package com.tvtools.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteLayoutAttachmentTest {
    @Test
    fun sharesVersionedGeometryAndQuickKeyOrder() {
        val layout = RemoteLayout(
            columns = 3,
            dpadSize = 300,
            oneHanded = true,
            expressive = false,
            hidden = setOf("volume", "media"),
            quickOrder = listOf("mute", "play", "home"),
            navigationKeyHeight = 60,
            navigationKeySpacing = 12,
        )

        val expected = """
            {
              "schema": 1,
              "columns": 3,
              "dpadSizeDp": 300,
              "oneHanded": true,
              "expressive": false,
              "navigationKeyHeightDp": 60,
              "navigationKeySpacingDp": 12,
              "hiddenSections": ["media", "volume"],
              "quickKeyOrder": ["mute", "play", "home"]
            }
        """.trimIndent() + "\n"

        assertEquals(expected, RemoteLayoutAttachment.encode(layout))
    }

    @Test
    fun unknownIdsAndOutOfRangeValuesAreExcludedOrNormalized() {
        val layout = RemoteLayout(
            columns = Int.MIN_VALUE,
            dpadSize = Int.MAX_VALUE,
            hidden = setOf("10.12.34.56", "living_room", "quick"),
            quickOrder = listOf("play", "secret_1234", "home", "play", "name\"\n"),
            navigationKeyHeight = 0,
            navigationKeySpacing = 100,
        )

        val data = RemoteLayoutAttachment.encode(layout)

        assertTrue(data.contains("\"columns\": 1"))
        assertTrue(data.contains("\"dpadSizeDp\": 340"))
        assertTrue(data.contains("\"navigationKeyHeightDp\": 48"))
        assertTrue(data.contains("\"navigationKeySpacingDp\": 16"))
        assertTrue(data.contains("\"hiddenSections\": [\"quick\"]"))
        assertTrue(data.contains("\"quickKeyOrder\": [\"play\", \"home\"]"))
        assertFalse(data.contains("10.12.34.56"))
        assertFalse(data.contains("living_room"))
        assertFalse(data.contains("secret_1234"))
        assertFalse(data.contains("name"))
    }
}
