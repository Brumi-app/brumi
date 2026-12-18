package app.brumi.ui.search

import app.brumi.core.data.settings.MyPlace
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnlyCandidateTest {
    private val dom = Place("Domplein", "Utrecht", GeoPoint(52.0907, 5.1214))
    private val station = Place("Utrecht Centraal", "Utrecht", GeoPoint(52.0894, 5.1101))
    private val home = MyPlace("home", "Thuis", "home", dom)

    @Test
    fun oneResultIsChosen() {
        assertEquals(dom, onlyCandidate(SearchUiState("domplein", listOf(dom)), SearchMode()))
    }

    @Test
    fun severalResultsAreNot() {
        assertNull(onlyCandidate(SearchUiState("utrecht", listOf(dom, station)), SearchMode()))
    }

    @Test
    fun noResultOrAnErrorChoosesNothing() {
        assertNull(onlyCandidate(SearchUiState("xyz"), SearchMode()))
        assertNull(onlyCandidate(SearchUiState("dom", listOf(dom), error = "502"), SearchMode()))
    }

    @Test
    fun aFittingMyPlaceCounts() {
        assertEquals(dom, onlyCandidate(SearchUiState("thuis", myPlaces = listOf(home)), SearchMode()))
        assertNull(onlyCandidate(SearchUiState("thuis", listOf(station), myPlaces = listOf(home)), SearchMode()))
    }

    @Test
    fun theSamePlaceTwiceIsOne() {
        assertEquals(dom, onlyCandidate(SearchUiState("domplein", listOf(dom), myPlaces = listOf(home)), SearchMode()))
    }
}
