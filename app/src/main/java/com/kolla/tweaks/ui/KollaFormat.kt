package com.kolla.tweaks.ui

import com.kolla.tweaks.feature.RestartTarget
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Russian pluralisation and date/time helpers shared by every screen (design.md §3.3).
 * Pure Kotlin: safe to use from unit tests.
 */

fun pluralRu(n: Int, one: String, few: String, many: String): String {
    val abs = kotlin.math.abs(n)
    val mod10 = abs % 10
    val mod100 = abs % 100
    return when {
        mod10 == 1 && mod100 != 11 -> one
        mod10 in 2..4 && mod100 !in 12..14 -> few
        else -> many
    }
}

/** «1 твик», «2 твика», «5 твиков». */
fun tweakCount(n: Int): String = "$n ${pluralRu(n, "твик", "твика", "твиков")}"

/** «1 снимок», «2 снимка», «10 снимков». */
fun snapshotCount(n: Int): String = "$n ${pluralRu(n, "снимок", "снимка", "снимков")}"

/** «1 ошибка», «2 ошибки», «5 ошибок». */
fun errorCount(n: Int): String = "$n ${pluralRu(n, "ошибка", "ошибки", "ошибок")}"

/** «1 область», «4 области», «5 областей». */
fun scopeCount(n: Int): String = "$n ${pluralRu(n, "область", "области", "областей")}"

/** «1 твик включён», «2 твика включено», «7 твиков включено». */
fun enabledTweaksPhrase(n: Int): String = when {
    n == 1 -> "1 твик включён"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "$n твика включено"
    else -> "$n твиков включено"
}

/** «1 твик ждёт перезапуска», «2 твика ждут перезапуска», «5 твиков ждут перезапуска». */
fun pendingTweaksPhrase(n: Int): String = when {
    n == 1 -> "1 твик ждёт перезапуска"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "$n твика ждут перезапуска"
    else -> "$n твиков ждут перезапуска"
}

/** «1 ждёт перезапуска», «2 ждут перезапуска». */
fun pendingVerbPhrase(n: Int): String =
    "$n ${pluralRu(n, "ждёт", "ждут", "ждут")} перезапуска"

/** Short name of a restart target used inside sentences: «System UI», «GameCube», «мягкая перезагрузка». */
fun restartTargetShort(target: RestartTarget?): String = when (target) {
    RestartTarget.SYSTEM_UI -> "System UI"
    RestartTarget.GAMECUBE -> "GameCube"
    RestartTarget.SOFT_REBOOT -> "мягкая перезагрузка"
    RestartTarget.NONE, null -> ""
}

/** Action title for restarting a target: «Перезапустить System UI», «Перезапустить GameCube». */
fun restartTargetAction(target: RestartTarget): String = when (target) {
    RestartTarget.SYSTEM_UI -> "Перезапустить System UI"
    RestartTarget.GAMECUBE -> "Перезапустить GameCube"
    RestartTarget.SOFT_REBOOT -> "Мягкая перезагрузка"
    RestartTarget.NONE -> "Перезапустить"
}

// ---------------------------------------------------------------------------------------------
// Time formatting (Locale.getDefault(), 24 h)
// ---------------------------------------------------------------------------------------------

private val MONTHS_SHORT_RU = arrayOf(
    "янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек",
)

/** «18:42». */
fun formatTime(epochMs: Long, locale: Locale = Locale.getDefault()): String =
    SimpleDateFormat("HH:mm", locale).format(Date(epochMs))

/** «1 янв, 18:42» (adds the year when it differs from [now]). */
fun formatDateTime(
    epochMs: Long,
    now: Long = System.currentTimeMillis(),
    locale: Locale = Locale.getDefault(),
): String {
    val cal = Calendar.getInstance(locale).apply { timeInMillis = epochMs }
    val nowCal = Calendar.getInstance(locale).apply { timeInMillis = now }
    val month = MONTHS_SHORT_RU[cal.get(Calendar.MONTH)]
    val day = cal.get(Calendar.DAY_OF_MONTH)
    val time = SimpleDateFormat("HH:mm", locale).format(Date(epochMs))
    return if (cal.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR)) {
        "$day $month, $time"
    } else {
        "$day $month ${cal.get(Calendar.YEAR)}, $time"
    }
}

/**
 * Relative time: «только что», «2 мин назад», «3 ч назад» (up to 24 h), otherwise «1 янв, 18:42».
 */
fun formatRelative(
    epochMs: Long,
    now: Long = System.currentTimeMillis(),
    locale: Locale = Locale.getDefault(),
): String {
    val diff = now - epochMs
    if (diff < 0) return "только что"
    val minutes = diff / 60_000L
    val hours = diff / 3_600_000L
    return when {
        diff < 60_000L -> "только что"
        minutes < 60L -> "$minutes мин назад"
        hours < 24L -> "$hours ч назад"
        else -> formatDateTime(epochMs, now, locale)
    }
}

/** «18:42:07» — timestamps in logs. */
fun formatTimeSeconds(epochMs: Long, locale: Locale = Locale.getDefault()): String =
    SimpleDateFormat("HH:mm:ss", locale).format(Date(epochMs))
