package com.househunt.tracker.data

import java.util.Locale
import kotlin.math.roundToInt

const val DEFAULT_CURRENCY = "AED"

enum class StatusFilter {
    ALL,
    NEW,
    SHORTLISTED,
    CONTACTED,
    VISITED,
}

enum class SortOrder {
    RENT_ASC,
    RENT_DESC,
    NAME,
    UPDATED,
}

data class RentStats(
    val count: Int,
    val min: Double?,
    val max: Double?,
    val average: Double?,
    val cheapestId: String?,
    val currencies: List<String>,
)

sealed interface ContactAction {
    data class Phone(val number: String) : ContactAction
    data class Email(val address: String) : ContactAction
}

object ListingLogic {
    fun matchesQuery(listing: Listing, query: String): Boolean {
        val needle = query.trim()
        if (needle.isEmpty()) return true
        val rentText = listing.monthlyRent.toString()
        return listOf(
            listing.buildingName,
            listing.description,
            listing.contact,
            listing.notes,
            listing.currency,
            rentText,
        ).any { it.contains(needle, ignoreCase = true) } ||
            listing.badges().any { it.contains(needle, ignoreCase = true) }
    }

    fun matchesStatus(listing: Listing, filter: StatusFilter): Boolean = when (filter) {
        StatusFilter.ALL -> true
        StatusFilter.NEW -> !listing.shortlisted && !listing.contacted && !listing.visited
        StatusFilter.SHORTLISTED -> listing.shortlisted
        StatusFilter.CONTACTED -> listing.contacted
        StatusFilter.VISITED -> listing.visited
    }

    fun filter(listings: List<Listing>, query: String, status: StatusFilter): List<Listing> =
        listings.filter { matchesQuery(it, query) && matchesStatus(it, status) }

    fun sort(listings: List<Listing>, order: SortOrder): List<Listing> = when (order) {
        SortOrder.RENT_ASC -> listings.sortedWith(compareBy({ it.monthlyRent }, { it.buildingName.lowercase() }))
        SortOrder.RENT_DESC -> listings.sortedWith(compareByDescending<Listing> { it.monthlyRent }.thenBy { it.buildingName.lowercase() })
        SortOrder.NAME -> listings.sortedBy { it.buildingName.lowercase() }
        SortOrder.UPDATED -> listings.sortedByDescending { it.updatedAt }
    }

    fun stats(listings: List<Listing>): RentStats {
        if (listings.isEmpty()) {
            return RentStats(0, null, null, null, null, emptyList())
        }
        val cheapest = listings.minBy { it.monthlyRent }
        val currencies = listings.map { it.currency.ifBlank { DEFAULT_CURRENCY }.uppercase(Locale.US) }.distinct()
        return RentStats(
            count = listings.size,
            min = cheapest.monthlyRent,
            max = listings.maxOf { it.monthlyRent },
            average = listings.sumOf { it.monthlyRent } / listings.size,
            cheapestId = cheapest.id,
            currencies = currencies,
        )
    }

    fun formatRent(amount: Double, currency: String, locale: Locale = Locale.getDefault()): String {
        val code = currency.ifBlank { DEFAULT_CURRENCY }.uppercase(Locale.US)
        val cents = (amount * 100.0).roundToInt()
        val formatted = if (cents % 100 == 0) {
            String.format(locale, "%,.0f", cents / 100.0)
        } else {
            String.format(locale, "%,.2f", cents / 100.0)
        }
        return "$code $formatted"
    }

    fun formatCoordinate(value: Double): String = String.format(Locale.US, "%.6f", value)

    fun mapLink(latitude: Double, longitude: Double): String =
        "https://maps.google.com/?q=${formatCoordinate(latitude)},${formatCoordinate(longitude)}"

    fun validLatitude(value: Double): Boolean = value in -90.0..90.0

    fun validLongitude(value: Double): Boolean = value in -180.0..180.0

    fun parseCoordinatePair(text: String): Pair<Double, Double>? {
        val match = PAIR.find(text.trim()) ?: return null
        val latitude = match.groupValues[1].toDouble()
        val longitude = match.groupValues[2].toDouble()
        if (!validLatitude(latitude) || !validLongitude(longitude)) return null
        return latitude to longitude
    }

    fun contactAction(contact: String): ContactAction? {
        val value = contact.trim()
        if (value.contains("@") && value.substringAfter("@").contains(".")) {
            return ContactAction.Email(value)
        }
        val digits = value.filter { it.isDigit() }
        if (digits.length >= 5) {
            val number = value.filter { it.isDigit() || it == '+' }
            return ContactAction.Phone(number)
        }
        return null
    }

    private val PAIR = Regex("""(-?\d+(?:\.\d+)?)\s*[, ]\s*(-?\d+(?:\.\d+)?)""")
}
