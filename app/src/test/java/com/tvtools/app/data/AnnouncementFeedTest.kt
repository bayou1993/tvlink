package com.tvtools.app.data

import java.io.ByteArrayInputStream
import java.io.IOException
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AnnouncementFeedTest {
    @Test
    fun emptyFeed() {
        assertEquals(emptyList<Announcement>(), AnnouncementFeed.parse(feed()))
    }

    @Test
    fun newestFirstAndMultilinePlainText() {
        val entries = AnnouncementFeed.parse(feed(
            notice(title = "Earlier", date = "2026-11-01"),
            notice(title = "Later", message = """First line\n<b>Plain text</b>""", date = "2026-11-29"),
        ))
        assertEquals(listOf("Later", "Earlier"), entries.map(Announcement::title))
        assertEquals(LocalDate.of(2026, 11, 29), entries.first().publishedOn)
        assertEquals("First line\n<b>Plain text</b>", entries.first().message)
    }

    @Test
    fun invalidSchemaOrDocumentRejected() {
        val deep = "[".repeat(2000) + "]".repeat(2000)
        listOf(
            """{"schema":2,"announcements":[]}""",
            """{"schema":"1","announcements":[]}""",
            """{"schema":1,"schema":1,"announcements":[]}""",
            """{"schema":1,"announcements":[],"extra":$deep}""",
            """{"schema":1,"announcements":[],}""",
            """{"schema":1,"announcements":[]}[]""",
            """{"announcements":[]}""",
        ).forEach { invalid ->
            assertThrows(IOException::class.java) { AnnouncementFeed.parse(invalid) }
        }
    }

    @Test
    fun invalidNoticeRejected() {
        listOf(
            """{"title":"Notice","message":[],"publishedOn":"2026-11-29"}""",
            """{"title":"Notice","title":"Second","message":"Text","publishedOn":"2026-11-29"}""",
            """{"title":"Notice","message":"Text","publishedOn":"2026-11-29","url":"https://example.test"}""",
            """{"title":"Notice","publishedOn":"2026-11-29"}""",
            notice(date = "2026-02-29"),
            notice(title = " "),
            notice(title = "A".repeat(121)),
            notice(message = "A".repeat(2001)),
        ).forEach { invalid ->
            assertThrows(IOException::class.java) { AnnouncementFeed.parse(feed(invalid)) }
        }
        assertThrows(IOException::class.java) {
            AnnouncementFeed.parse(feed(*Array(21) { notice() }))
        }
    }

    @Test
    fun responseByteLimitAndEncoding() {
        val limit = AnnouncementFeed.maxBytes
        val valid = ByteArrayInputStream(ByteArray(limit) { 'A'.code.toByte() })
        assertEquals(limit, AnnouncementFeed.readText(valid).length)
        val oversized = ByteArrayInputStream(ByteArray(limit + 1))
        assertThrows(IOException::class.java) { AnnouncementFeed.readText(oversized) }
        val invalidUtf8 = ByteArrayInputStream(byteArrayOf(0xc3.toByte(), 0x28))
        assertThrows(IOException::class.java) { AnnouncementFeed.readText(invalidUtf8) }
    }

    private fun notice(
        title: String = "Notice",
        message: String = "Message",
        date: String = "2026-11-29",
    ): String = """{"title":"$title","message":"$message","publishedOn":"$date"}"""

    private fun feed(vararg entries: String): String =
        """{"schema":1,"announcements":[""" + entries.joinToString(",") + "]}"
}
