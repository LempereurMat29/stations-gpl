package com.gplroute.app.data

/** Niveau de prix d'une station par rapport aux autres stations affichées. */
enum class PriceTier { CHEAP, MEDIUM, EXPENSIVE }

/**
 * Découpe les prix affichés en trois tiers : le tiers le moins cher (vert),
 * le tiers du milieu (orange) et le tiers le plus cher (rouge).
 */
class PriceTiers private constructor(private val low: Double, private val high: Double) {
    fun tier(price: Double): PriceTier = when {
        price <= low -> PriceTier.CHEAP
        price < high -> PriceTier.MEDIUM
        else -> PriceTier.EXPENSIVE
    }

    companion object {
        fun of(prices: List<Double>): PriceTiers {
            val p = prices.sorted()
            if (p.isEmpty()) return PriceTiers(Double.MAX_VALUE, Double.MAX_VALUE)
            val low = p[(p.size - 1) / 3]
            val high = p[(2 * (p.size - 1) + 2) / 3]
            // Moins de 3 prix différents : pas assez d'écart pour parler de « cher ».
            return if (high <= low) PriceTiers(high, Double.MAX_VALUE) else PriceTiers(low, high)
        }
    }
}

/** Initiales et couleur de l'enseigne, d'après le nom OpenStreetMap. */
object BrandStyle {
    private val brands = listOf(
        "total" to 0xFFE30613, "intermarch" to 0xFFC8102E, "leclerc" to 0xFF005DA4,
        "carrefour" to 0xFF004E9F, "auchan" to 0xFFE2001A, "super u" to 0xFF1D4F91,
        "hyper u" to 0xFF1D4F91, "système u" to 0xFF1D4F91, "systeme u" to 0xFF1D4F91,
        "avia" to 0xFF1B3F8F, "esso" to 0xFF0B4EA2, "bp" to 0xFF007F00, "shell" to 0xFFDD1D21,
        "dyneff" to 0xFFE30613, "casino" to 0xFFD2232A, "netto" to 0xFFE30613, "elan" to 0xFF2E7D32,
    )

    /** Couleur ARGB de l'enseigne, ou null si inconnue. */
    fun color(name: String?): Long? {
        val n = name?.lowercase() ?: return null
        return brands.firstOrNull { n.contains(it.first) }?.second
    }

    fun initials(name: String?, fallback: String): String {
        val words = (name ?: fallback).split(' ', '-', '.', '\'')
            .filter { w -> w.length > 1 && w.first().isLetter() }
        return when {
            words.isEmpty() -> "?"
            words.size == 1 -> words[0].take(2).uppercase()
            else -> (words[0].take(1) + words[1].take(1)).uppercase()
        }
    }
}
