package com.example.ui.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

object FormatUtils {
    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatDuration(seconds: Long): String {
        if (seconds <= 0L) return "—"
        val mins = seconds / 60
        val secs = seconds % 60
        return if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
    }

    fun parseIsoMillis(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return try {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            fmt.parse(iso)?.time
        } catch (_: Exception) {
            null
        }
    }

    fun formatExpiryCountdown(expiresAtIso: String, isArabic: Boolean): Pair<Boolean, String> {
        val target = parseIsoMillis(expiresAtIso) ?: return false to "—"
        val diffMs = target - System.currentTimeMillis()
        if (diffMs <= 0L) return true to if (isArabic) "منتهي" else "Expired"
        val days = diffMs / (1000L * 60L * 60L * 24L)
        val hours = (diffMs / (1000L * 60L * 60L)) % 24L
        return false to when {
            days >= 1L -> if (isArabic) "${days}ي ${hours}س" else "${days}d ${hours}h"
            else -> if (isArabic) "${hours}س" else "${hours}h"
        }
    }

    fun formatEpoch(seconds: Long, isArabic: Boolean): String {
        if (seconds <= 0L) return "—"
        val locale = if (isArabic) Locale("ar") else Locale.US
        return SimpleDateFormat("dd MMM, HH:mm", locale).format(Date(seconds * 1000L))
    }

    fun computeElapsedSeconds(startedIso: String?, completedIso: String?): Long {
        val start = parseIsoMillis(startedIso) ?: return 0L
        val end = parseIsoMillis(completedIso) ?: System.currentTimeMillis()
        return abs(end - start) / 1000L
    }
}
