package com.househunt.tracker

import com.househunt.tracker.data.Listing
import com.househunt.tracker.data.ListingLogic
import com.househunt.tracker.data.SortOrder
import com.househunt.tracker.data.StatusFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListingLogicTest {
    @Test
    fun sortByRentPutsTheCheapestFirst() {
        val listings = listOf(place("b", 8000.0), place("a", 4500.0), place("c", 4500.0))
        val sorted = ListingLogic.sort(listings, SortOrder.RENT_ASC).map { it.buildingName }
        assertEquals(listOf("a", "c", "b"), sorted)
    }

    @Test
    fun searchMatchesNotesAndRent() {
        val listings = listOf(
            place("Marina Gate", 7000.0, notes = "noisy generator"),
            place("Creek Tower", 9000.0),
        )
        assertEquals(1, ListingLogic.filter(listings, "generator", StatusFilter.ALL).size)
        assertEquals("Creek Tower", ListingLogic.filter(listings, "9000", StatusFilter.ALL).single().buildingName)
    }

    @Test
    fun newFilterSkipsPlacesThatAreMarked() {
        val listings = listOf(
            place("New", 1000.0),
            place("Kept", 2000.0, shortlisted = true),
            place("Seen", 3000.0, visited = true, contacted = true),
        )
        assertEquals(listOf("New"), ListingLogic.filter(listings, "", StatusFilter.NEW).map { it.buildingName })
        assertEquals(listOf("Seen"), ListingLogic.filter(listings, "", StatusFilter.VISITED).map { it.buildingName })
    }

    @Test
    fun statsUseTheLowestRent() {
        val listings = listOf(place("high", 9000.0, id = "h"), place("low", 4000.0, id = "l"))
        val stats = ListingLogic.stats(listings)
        assertEquals(4000.0, stats.min)
        assertEquals(9000.0, stats.max)
        assertEquals("l", stats.cheapestId)
        assertEquals(6500.0, stats.average)
    }

    @Test
    fun coordinatesRejectOutOfRangeAndAcceptAPastedPair() {
        assertFalse(ListingLogic.validLatitude(91.0))
        assertTrue(ListingLogic.validLongitude(55.2708))
        assertEquals(25.2048 to 55.2708, ListingLogic.parseCoordinatePair("25.2048, 55.2708"))
        assertNull(ListingLogic.parseCoordinatePair("no pin"))
        assertEquals(
            "https://maps.google.com/?q=25.204800,55.270800",
            ListingLogic.mapLink(25.2048, 55.2708),
        )
    }

    private fun place(
        name: String,
        rent: Double,
        id: String = name,
        notes: String = "",
        shortlisted: Boolean = false,
        contacted: Boolean = false,
        visited: Boolean = false,
    ) = Listing(
        id = id,
        buildingName = name,
        description = "",
        monthlyRent = rent,
        currency = "AED",
        contact = "",
        photo1 = null,
        photo2 = null,
        latitude = null,
        longitude = null,
        shortlisted = shortlisted,
        contacted = contacted,
        visited = visited,
        notes = notes,
        createdAt = 0,
        updatedAt = 0,
    )
}
