package dev.alder

import org.junit.Assert.assertEquals
import org.junit.Test

class GenreChipsTest {
    @Test fun regionAndLanguageCodesAreNotChips() {
        assertEquals(listOf("Drama", "Sci-Fi"), catalogGenres(listOf("Drama", "DE", "SE", "EN", "IT", "Sci-Fi")))
    }

    @Test fun shortNamesThatAreNotCodesStay() {
        assertEquals(listOf("VR"), catalogGenres(listOf("VR", "IT")))
    }

    @Test fun allIsStillDropped() {
        assertEquals(listOf("Drama"), catalogGenres(listOf("All", "ALL", "Drama")))
    }
}
