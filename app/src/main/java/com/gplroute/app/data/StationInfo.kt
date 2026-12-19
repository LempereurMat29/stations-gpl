package com.gplroute.app.data

import java.time.Duration
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

/** Horaires d'une journée : fermée, ou plages d'ouverture en minutes depuis minuit. */
data class DayHours(val closed: Boolean, val ranges: List<Pair<Int, Int>>)

/** Horaires de la semaine, jours numérotés 1 (lundi) à 7 (dimanche). Code Kotlin pur, testé. */
data class WeekHours(val days: Map<Int, DayHours>) {
    /** Ouvert à cette heure ? null si l'information manque pour ce jour. */
    fun isOpenAt(t: LocalDateTime): Boolean? {
        val minute = t.hour * 60 + t.minute
        val today = days[t.dayOfWeek.value]
        // Plage de la veille qui déborde après minuit (ex. 22h00 -> 02h00).
        val yesterday = days[t.minusDays(1).dayOfWeek.value]
        if (yesterday != null && !yesterday.closed &&
            yesterday.ranges.any { (o, f) -> f < o && minute < f }
        ) return true
        if (today == null) return null
        if (today.closed) return false
        if (today.ranges.isEmpty()) return null
        return today.ranges.any { (o, f) ->
            when {
                f > o -> minute in o until f
                f < o -> minute >= o            // se termine après minuit
                else -> true                    // ouverture = fermeture : 24h/24
            }
        }
    }

    companion object {
        /** « 07.00 » ou « 07:00 » -> minutes depuis minuit. */
        fun parseTime(s: String): Int? {
            val p = s.trim().split('.', ':', 'h')
            val h = p.getOrNull(0)?.toIntOrNull() ?: return null
            val m = p.getOrNull(1)?.toIntOrNull() ?: 0
            return (h * 60 + m).coerceIn(0, 24 * 60)
        }
    }
}

/** Fraîcheur du prix GPL. */
enum class PriceStatus {
    /** Mis à jour il y a moins de 7 jours. */
    FRESH,
    /** Pas de changement depuis longtemps, mais la station transmet ses autres prix : sans doute toujours bon. */
    UNCHANGED,
    /** Station qui ne transmet plus rien depuis plus de 7 jours. */
    STALE,
}

object PriceAge {
    fun status(priceUpdated: String?, lastActivity: String?, now: LocalDateTime = LocalDateTime.now(), days: Long = 7): PriceStatus = when {
        !isStale(priceUpdated, now, days) -> PriceStatus.FRESH
        lastActivity != null && parse(lastActivity) != null && !isStale(lastActivity, now, days) -> PriceStatus.UNCHANGED
        else -> PriceStatus.STALE
    }

    /** Date de mise à jour du prix (ISO 8601, avec ou sans fuseau). */
    fun parse(iso: String?): LocalDateTime? {
        if (iso.isNullOrBlank()) return null
        val iso = iso.trim().replace(' ', 'T')
        return runCatching {
            OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
        }.getOrNull() ?: runCatching { LocalDateTime.parse(iso.take(19)) }.getOrNull()
    }

    /** Prix non mis à jour depuis plus de [days] jours. */
    fun isStale(iso: String?, now: LocalDateTime = LocalDateTime.now(), days: Long = 7): Boolean {
        val t = parse(iso) ?: return false
        return Duration.between(t, now).toDays() >= days
    }
}
