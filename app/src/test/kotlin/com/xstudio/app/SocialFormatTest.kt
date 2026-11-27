package com.xstudio.app

import com.xstudio.app.data.model.DirectMessage
import com.xstudio.app.data.model.LastMessagePreview
import com.xstudio.app.network.SocialApi
import com.xstudio.app.xsocial.SocialFormat
import java.time.ZoneId
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialFormatTest {
    private val utc = ZoneId.of("UTC")
    private val us = Locale.US
    private val base = SocialFormat.parseIso("2026-11-14T12:00:00+00:00")!!

    @Test fun parseIsoAcceptsPostgresTimestamps() {
        assertNotNull(SocialFormat.parseIso("2026-11-05T14:03:22.123456+00:00"))
        assertNotNull(SocialFormat.parseIso("2026-11-05T14:03:22Z"))
        assertNull(SocialFormat.parseIso(""))
        assertNull(SocialFormat.parseIso("not a date"))
    }

    @Test fun timeAgoBuckets() {
        val iso = "2026-11-14T12:00:00+00:00"
        assertEquals("now", SocialFormat.timeAgo(iso, base + 10_000, utc, us))
        assertEquals("5m", SocialFormat.timeAgo(iso, base + 5 * 60_000, utc, us))
        assertEquals("3h", SocialFormat.timeAgo(iso, base + 3 * 3_600_000L, utc, us))
        assertEquals("4d", SocialFormat.timeAgo(iso, base + 4 * 86_400_000L, utc, us))
    }

    @Test fun timeAgoFallsBackToShortDate() {
        val iso = "2026-11-05T14:03:22+00:00"
        assertEquals("Nov 5", SocialFormat.timeAgo(iso, base + 9 * 86_400_000L, utc, us))
    }

    @Test fun dayLabelAndMonthYearMatchWebsite() {
        assertEquals("Fri, Oct 30", SocialFormat.dayLabel("2026-10-30T09:00:00+00:00", utc, us))
        assertEquals("October 2026", SocialFormat.monthYear("2026-10-30T09:00:00+00:00", utc, us))
    }

    @Test fun fmtCount() {
        assertEquals("0", SocialFormat.fmtCount(0))
        assertEquals("999", SocialFormat.fmtCount(999))
        assertEquals("1K", SocialFormat.fmtCount(1000))
        assertEquals("1.2K", SocialFormat.fmtCount(1200))
        assertEquals("1.5M", SocialFormat.fmtCount(1_500_000))
    }

    @Test fun avatarHueMatchesWebsiteHash() {
        assertEquals(97, SocialFormat.avatarHue("a"))
        assertEquals(225, SocialFormat.avatarHue("ab"))
        assertEquals(SocialFormat.avatarColorArgb("zellprst"), SocialFormat.avatarColorArgb("zellprst"))
        val c = SocialFormat.avatarColorArgb("mas")
        assertEquals(0xFF, (c ushr 24) and 0xFF)
    }

    @Test fun validators() {
        assertTrue(SocialFormat.isValidEmail("a@b.co"))
        assertFalse(SocialFormat.isValidEmail("a@b"))
        assertFalse(SocialFormat.isValidEmail("a b@c.de"))
        assertTrue(SocialFormat.isValidSignupUsername("xstudio_1"))
        assertFalse(SocialFormat.isValidSignupUsername("ab"))
        assertFalse(SocialFormat.isValidSignupUsername("has space"))
        assertTrue(SocialFormat.isValidProfileUsername("Xstudio.dev"))
        assertFalse(SocialFormat.isValidProfileUsername("no!"))
    }

    @Test fun mergeMessagesSortsAndDeduplicates() {
        fun m(id: String, t: String, body: String) = DirectMessage(id = id, body = body, createdAt = t)
        val a = listOf(m("m3", "2026-10-31T10:00:00+00:00", "old"), m("m1", "2026-10-30T10:00:00+00:00", "hello"))
        val b = listOf(m("m2", "2026-10-30T11:00:00+00:00", "hi"), m("m3", "2026-10-31T10:00:00+00:00", "new"))
        val merged = SocialFormat.mergeMessages(a, b)
        assertEquals(listOf("m1", "m2", "m3"), merged.map { it.id })
        assertEquals("new", merged.last().body)
    }

    @Test fun chatPreviewLikeWebsite() {
        assertEquals("No messages yet", SocialFormat.chatPreview(null, "me"))
        assertEquals("You: check this", SocialFormat.chatPreview(LastMessagePreview(senderId = "me", body = "check this"), "me"))
        assertEquals("Photo", SocialFormat.chatPreview(LastMessagePreview(senderId = "x", hasAttachment = true), "me"))
        assertEquals("You: Message deleted", SocialFormat.chatPreview(LastMessagePreview(senderId = "me", deleted = true), "me"))
    }

    @Test fun rpcArgsBuilderEncodesNullsListsAndNumbers() {
        val o = SocialApi.args("p_a" to null, "p_b" to "x", "p_c" to 5, "p_d" to listOf("1", "2"), "p_e" to true).jsonObject
        assertEquals(JsonNull, o["p_a"])
        assertEquals(JsonPrimitive("x"), o["p_b"])
        assertEquals(JsonPrimitive(5), o["p_c"])
        assertEquals(2, (o["p_d"] as JsonArray).size)
        assertEquals(JsonPrimitive(true), o["p_e"])
    }
}
