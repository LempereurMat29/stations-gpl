package com.gplroute.app.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Fête du moment : symboles du fond d'écran et petit message. */
data class Holiday(val name: String, val greeting: String, val symbols: List<String>)

/** Calendrier des fêtes françaises. Code Kotlin pur, testé. */
object Holidays {
    private val NOEL = Holiday("Noël", "Joyeux Noël !", listOf("❄️", "🎄", "⭐", "🎁"))
    private val NOUVEL_AN = Holiday("Nouvel An", "Bonne année !", listOf("🎆", "✨", "🥂", "🎉"))
    private val EPIPHANIE = Holiday("Épiphanie", "Bonne galette des rois !", listOf("👑", "⭐", "🥧"))
    private val CHANDELEUR = Holiday("Chandeleur", "Bonne Chandeleur !", listOf("🥞", "🕯️"))
    private val VALENTIN = Holiday("Saint-Valentin", "Joyeuse Saint-Valentin !", listOf("❤️", "💕", "🌹"))
    private val PAQUES = Holiday("Pâques", "Joyeuses Pâques !", listOf("🥚", "🐣", "🐰", "🌷"))
    private val PREMIER_MAI = Holiday("1er mai", "Bon 1er mai !", listOf("🌿", "🔔"))
    private val FETE_MERES = Holiday("Fête des mères", "Bonne fête à toutes les mamans !", listOf("💐", "🌸", "💝"))
    private val MUSIQUE = Holiday("Fête de la musique", "Bonne fête de la musique !", listOf("🎵", "🎸", "🎶"))
    private val QUATORZE = Holiday("14 juillet", "Bon 14 juillet !", listOf("🇫🇷", "🎆", "✨"))
    private val HALLOWEEN = Holiday("Halloween", "Joyeux Halloween !", listOf("🎃", "🦇", "👻"))

    /** Dimanche de Pâques (algorithme de Meeus, calendrier grégorien). */
    fun easter(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }

    /** Fête des mères : dernier dimanche de mai, ou premier dimanche de juin si c'est la Pentecôte. */
    fun mothersDay(year: Int): LocalDate {
        val last = LocalDate.of(year, 5, 31).with(TemporalAdjusters.lastInMonth(DayOfWeek.SUNDAY))
        return if (last == easter(year).plusDays(49)) last.plusWeeks(1) else last
    }

    private fun LocalDate.inRange(from: LocalDate, to: LocalDate) = !isBefore(from) && !isAfter(to)

    fun at(date: LocalDate): Holiday? {
        val y = date.year
        fun d(m: Int, day: Int) = LocalDate.of(y, m, day)
        val easter = easter(y)
        val mothers = mothersDay(y)
        return when {
            date.inRange(d(12, 1), d(12, 26)) -> NOEL
            date.inRange(d(12, 27), d(12, 31)) || date.inRange(d(1, 1), d(1, 5)) -> NOUVEL_AN
            date.inRange(d(1, 6), d(1, 10)) -> EPIPHANIE
            date.inRange(d(1, 31), d(2, 2)) -> CHANDELEUR
            date.inRange(d(2, 12), d(2, 14)) -> VALENTIN
            date.inRange(easter.minusDays(7), easter.plusDays(1)) -> PAQUES
            date.inRange(d(4, 29), d(5, 1)) -> PREMIER_MAI
            date.inRange(mothers.minusDays(3), mothers) -> FETE_MERES
            date.inRange(d(6, 20), d(6, 21)) -> MUSIQUE
            date.inRange(d(7, 12), d(7, 14)) -> QUATORZE
            date.inRange(d(10, 25), d(10, 31)) -> HALLOWEEN
            else -> null
        }
    }
}
