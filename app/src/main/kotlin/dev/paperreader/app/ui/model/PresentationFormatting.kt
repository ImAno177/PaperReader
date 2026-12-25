package dev.paperreader.app.ui.model

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import dev.paperreader.app.R
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs

enum class PaperDateFormat(
    val storageKey: String,
) {
    DEFAULT("default"),
    US_SHORT("us-short"),
    EUROPEAN("european"),
    ISO("iso"),
    LONG("long"),
    ;

    companion object {
        fun fromStorageKey(value: String?): PaperDateFormat = entries
            .firstOrNull { it.storageKey == value }
            ?: DEFAULT
    }
}

private val mediumDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
private val defaultDateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
private val usShortDateTime = DateTimeFormatter.ofPattern("MM/dd/yy HH:mm")
private val europeanDateTime = DateTimeFormatter.ofPattern("dd/MM/yy HH:mm")
private val isoDateTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private val longDateTime = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm")

fun LocalDate.toDisplayDate(locale: Locale): String = mediumDate.withLocale(locale).format(this)

fun Instant.toDisplayDateTime(
    locale: Locale,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String = toDisplayDateTime(PaperDateFormat.DEFAULT, locale, zoneId)

fun Instant.toDisplayDateTime(
    format: PaperDateFormat,
    locale: Locale,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    val formatter = when (format) {
        PaperDateFormat.DEFAULT -> defaultDateTime
        PaperDateFormat.US_SHORT -> usShortDateTime
        PaperDateFormat.EUROPEAN -> europeanDateTime
        PaperDateFormat.ISO -> isoDateTime
        PaperDateFormat.LONG -> longDateTime
    }
    return formatter.withLocale(locale).format(atZone(zoneId))
}

fun Instant.toRelativeDisplayTime(resources: Resources, now: Instant = Instant.now()): String {
    val seconds = Duration.between(this, now).seconds
    val future = seconds < 0
    val magnitude = abs(seconds)
    if (magnitude < 60) return resources.getString(R.string.relative_time_just_now)
    val (amount, unitRes) = when {
        magnitude < 60 * 60 -> magnitude / 60 to R.plurals.relative_time_minutes
        magnitude < 24 * 60 * 60 -> magnitude / (60 * 60) to R.plurals.relative_time_hours
        magnitude < 7 * 24 * 60 * 60 -> magnitude / (24 * 60 * 60) to R.plurals.relative_time_days
        magnitude < 30 * 24 * 60 * 60 -> magnitude / (7 * 24 * 60 * 60) to R.plurals.relative_time_weeks
        magnitude < 365 * 24 * 60 * 60 -> magnitude / (30 * 24 * 60 * 60) to R.plurals.relative_time_months
        else -> magnitude / (365 * 24 * 60 * 60) to R.plurals.relative_time_years
    }
    val value = resources.getQuantityString(unitRes, amount.toInt(), amount)
    return resources.getString(
        if (future) R.string.relative_time_in else R.string.relative_time_ago,
        value,
    )
}

@Composable
@ReadOnlyComposable
internal fun appLocale(): Locale = LocalConfiguration.current.locales[0]
