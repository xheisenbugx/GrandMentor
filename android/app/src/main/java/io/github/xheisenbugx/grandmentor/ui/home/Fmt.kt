package io.github.xheisenbugx.grandmentor.ui.home

import android.icu.text.DateFormat
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.TimeZone
import android.icu.util.ULocale
import io.github.xheisenbugx.grandmentor.core.I18n
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

/** Locale-aware formatting like the web's Intl helpers (web/js/i18n.js), in the UI language. */
class Fmt(val i18n: I18n) {
    val locale: Locale = Locale.forLanguageTag(i18n.language.locale)
    private val uLocale = ULocale.forLocale(locale)

    /** `formatNumber(n)`. */
    fun number(n: Number): String = NumberFormat.getInstance(locale).format(n)

    /** `formatNumber(n, {min/max fraction digits})`. */
    fun decimal(n: Double, digits: Int): String = NumberFormat.getInstance(locale).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(n)

    /** One decimal at most ("87.4", "12"), like `formatNumber(Math.round(v*10)/10)`. */
    fun upTo1(n: Double): String = NumberFormat.getInstance(locale).apply { maximumFractionDigits = 1 }.format(Math.round(n * 10) / 10.0)

    /** Percent of a 0..1 ratio ("63%" / "63 %"). */
    fun percent(ratio: Double, digits: Int = 0): String = NumberFormat.getPercentInstance(locale).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(ratio)

    /** `formatDateIntl(date, opts)` with an ICU skeleton (`"EEEEMMMMd"`, `"MMMd"`, `"yMMMd"`, `"EEEEE"`). */
    fun date(instant: Instant, skeleton: String, utc: Boolean = false): String {
        val f = DateFormat.getInstanceForSkeleton(skeleton, uLocale)
        if (utc) f.timeZone = TimeZone.GMT_ZONE
        return f.format(Date.from(instant))
    }

    /** `ui.js formatRelative()`: "5 minutes ago", "yesterday", else a short date. */
    fun relative(iso: String, now: Instant = Instant.now()): String {
        val d = parseInstant(iso) ?: return ""
        val diff = (now.toEpochMilli() - d.toEpochMilli()) / 1000.0
        return when {
            diff < 45 -> i18n.t("ui.time.justNow")
            diff < 3600 -> i18n.t("ui.time.minutesAgo", "count" to Math.round(diff / 60))
            diff < 86400 -> i18n.t("ui.time.hoursAgo", "count" to Math.round(diff / 3600))
            diff < 172800 -> i18n.t("ui.time.yesterday")
            diff < 604800 -> i18n.t("ui.time.daysAgo", "count" to Math.round(diff / 86400))
            else -> shortDate(d, now)
        }
    }

    /** "Dec 6" this year, "Dec 6, 2025" otherwise. */
    fun shortDate(d: Instant, now: Instant = Instant.now()): String {
        val sameYear = d.atZone(ZoneId.systemDefault()).year == now.atZone(ZoneId.systemDefault()).year
        return date(d, if (sameYear) "MMMd" else "yMMMd")
    }

    /** library.js `formatGameDate()`: "Dec 6, 2026". */
    fun gameDate(iso: String): String = parseInstant(iso)?.let { date(it, "yMMMd") }.orEmpty()

    /** Profile "last active": a local calendar day as "today" / "yesterday" / "3 days ago" / a date. */
    fun activeDay(value: String, today: LocalDate = LocalDate.now()): String {
        val day = runCatching { LocalDate.parse(value) }.getOrNull() ?: return parseInstant(value)?.let { relative(value) }.orEmpty()
        val days = ChronoUnit.DAYS.between(day, today).coerceAtLeast(0)
        if (days < 7) {
            val r = RelativeDateTimeFormatter.getInstance(uLocale)
            return when (days) {
                0L -> r.format(RelativeDateTimeFormatter.Direction.THIS, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
                1L -> r.format(RelativeDateTimeFormatter.Direction.LAST, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
                else -> r.format(days.toDouble(), RelativeDateTimeFormatter.Direction.LAST, RelativeDateTimeFormatter.RelativeUnit.DAYS)
            }
        }
        val inst = day.atStartOfDay(ZoneId.systemDefault()).toInstant()
        return date(inst, if (day.year == today.year) "MMMd" else "yMMMd")
    }

    companion object {
        /** ISO instant, or a `YYYY-MM-DD` day (UTC midnight, like JS `new Date("2026-12-06")`). */
        fun parseInstant(s: String?): Instant? {
            if (s.isNullOrBlank()) return null
            return runCatching { Instant.parse(s) }.getOrNull()
                ?: runCatching { LocalDate.parse(s).atStartOfDay(ZoneOffset.UTC).toInstant() }.getOrNull()
                ?: runCatching { java.time.LocalDateTime.parse(s.replace(' ', 'T')).toInstant(ZoneOffset.UTC) }.getOrNull()
        }

        /** A UTC `YYYY-MM-DD` day at noon (safe for weekday names in any zone). */
        fun utcNoon(day: String): Instant? = runCatching { LocalDate.parse(day).atTime(12, 0).toInstant(ZoneOffset.UTC) }.getOrNull()
    }
}
