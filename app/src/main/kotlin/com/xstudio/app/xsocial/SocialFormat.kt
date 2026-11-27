package com.xstudio.app.xsocial

import com.xstudio.app.data.model.DirectMessage
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Pure helpers shared by the X Social screens. No Android dependencies so they run in JVM unit tests. */
object SocialFormat {

    /** Parses a Postgres/ISO timestamp (with or without offset) to epoch millis, or null. */
    fun parseIso(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()
    }

    /** "now", "5m", "3h", "4d", then "Nov 5" (same rules as the website's timeAgo). */
    fun timeAgo(
        iso: String?,
        nowMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault()
    ): String {
        val t = parseIso(iso) ?: return ""
        val s = max(0L, (nowMs - t) / 1000L)
        return when {
            s < 45 -> "now"
            s < 3600 -> max(1, (s / 60.0).roundToInt()).toString() + "m"
            s < 86_400 -> (s / 3600.0).roundToInt().toString() + "h"
            s < 86_400 * 7 -> (s / 86_400.0).roundToInt().toString() + "d"
            else -> DateTimeFormatter.ofPattern("MMM d", locale).withZone(zone).format(Instant.ofEpochMilli(t))
        }
    }

    /** "Fri, Oct 30" day separators in chat. */
    fun dayLabel(iso: String?, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val t = parseIso(iso) ?: return ""
        return DateTimeFormatter.ofPattern("EEE, MMM d", locale).withZone(zone).format(Instant.ofEpochMilli(t))
    }

    fun dayKey(iso: String?, zone: ZoneId = ZoneId.systemDefault()): String {
        val t = parseIso(iso) ?: return ""
        return Instant.ofEpochMilli(t).atZone(zone).toLocalDate().toString()
    }

    fun timeOfDay(iso: String?, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val t = parseIso(iso) ?: return ""
        return DateTimeFormatter.ofPattern("h:mm a", locale).withZone(zone).format(Instant.ofEpochMilli(t))
    }

    /** "Joined October 2026". */
    fun monthYear(iso: String?, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val t = parseIso(iso) ?: return ""
        return DateTimeFormatter.ofPattern("MMMM yyyy", locale).withZone(zone).format(Instant.ofEpochMilli(t))
    }

    /** 1200 -> 1.2K, 1500000 -> 1.5M */
    fun fmtCount(n: Int): String {
        val v = max(0, n)
        fun one(x: Double): String {
            val r = (x * 10).roundToInt() / 10.0
            return if (r % 1.0 == 0.0) r.toInt().toString() else r.toString()
        }
        return when {
            v < 1000 -> v.toString()
            v < 1_000_000 -> one(v / 1000.0) + "K"
            else -> one(v / 1_000_000.0) + "M"
        }
    }

    /** Same hash as the website's Avatar: h = (h*31 + code) % 360. */
    fun avatarHue(username: String): Int {
        var h = 0
        for (ch in username) h = (h * 31 + ch.code) % 360
        return h
    }

    /** hsl(hue 45% 38%) as an ARGB int, identical to the website's placeholder avatar colour. */
    fun avatarColorArgb(username: String): Int {
        val h = avatarHue(username).toDouble()
        val s = 0.45
        val l = 0.38
        val c = (1 - abs(2 * l - 1)) * s
        val x = c * (1 - abs((h / 60.0) % 2 - 1))
        val m = l - c / 2
        val (r1, g1, b1) = when {
            h < 60 -> Triple(c, x, 0.0)
            h < 120 -> Triple(x, c, 0.0)
            h < 180 -> Triple(0.0, c, x)
            h < 240 -> Triple(0.0, x, c)
            h < 300 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        fun ch(v: Double) = ((v + m) * 255).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(r1) shl 16) or (ch(g1) shl 8) or ch(b1)
    }

    private val emailRe = Regex("^\\S+@\\S+\\.\\S+$")
    private val signupNameRe = Regex("^[A-Za-z0-9_]{3,20}$")
    private val profileNameRe = Regex("^[a-z0-9_.]{3,24}$")

    fun isValidEmail(s: String) = emailRe.matches(s.trim())
    fun isValidSignupUsername(s: String) = signupNameRe.matches(s.trim())
    fun isValidProfileUsername(s: String) = profileNameRe.matches(s.trim().lowercase())

    /** Sorted merge of two message lists by time then id; later list wins on equal ids. */
    fun mergeMessages(a: List<DirectMessage>, b: List<DirectMessage>): List<DirectMessage> {
        val m = LinkedHashMap<String, DirectMessage>()
        for (x in a) m[x.id] = x
        for (x in b) m[x.id] = x
        return m.values.sortedWith(
            compareBy<DirectMessage>({ parseIso(it.createdAt) ?: Long.MIN_VALUE }, { it.id })
        )
    }

    fun chatPreview(last: com.xstudio.app.data.model.LastMessagePreview?, meId: String): String {
        if (last == null) return "No messages yet"
        val who = if (last.senderId == meId) "You: " else ""
        if (last.deleted) return who + "Message deleted"
        if (last.hasAttachment && last.body.isNullOrBlank()) return who + "Photo"
        return who + (last.body ?: "")
    }
}
