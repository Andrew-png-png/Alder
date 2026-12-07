package dev.alder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickSearchTest {
    @Test
    fun urlUsesTheFirstLetterFolderAndEncodedQuery() {
        assertEquals("https://sg.media-imdb.com/suggests/s/Sex%20and%20the%20City.json", QuickSearch.url("Sex and the City"))
        assertEquals("https://sg.media-imdb.com/suggests/m/matrix.json", QuickSearch.url("matrix"))
    }

    @Test
    fun parseKeepsFilmsAndShowsWithAnImdbId() {
        val answer = """imdb${'$'}matrix({"d":[
            {"id":"tt0133093","l":"The Matrix","q":"feature","y":1999,"i":["https://m.media-amazon.com/images/poster.jpg",675,1000]},
            {"id":"tt0234215","l":"The Matrix Reloaded","q":"feature","y":2003},
            {"id":"tt0106062","l":"Matrix","q":"tv series","y":1993},
            {"id":"/guide/","l":"Holiday Watch Guide"},
            {"id":"tt9999999","l":"Some Game","q":"video game","y":2020}
        ]})"""

        val titles = QuickSearch.parse(answer)

        assertEquals(listOf("tt0133093", "tt0234215", "tt0106062"), titles.map { it.id })
        assertEquals(listOf("movie", "movie", "series"), titles.map { it.type })
        assertEquals(listOf("1999", "2003", "1993"), titles.map { it.year })
        assertEquals("https://m.media-amazon.com/images/poster.jpg", titles.first().poster)
    }

    @Test
    fun parseSurvivesAnAnswerThatIsNotJson() {
        assertTrue(QuickSearch.parse("Service Unavailable").isEmpty())
        assertTrue(QuickSearch.parse("imdb${'$'}x({\"d\":[]})").isEmpty())
    }
}
