package ua.svitlo.mobile

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AddressClientTest {
    @Test fun configuredOnlyWithHttpsAndNoCredentials() {
        for (base in listOf("", "http://example.test", "https://name@example.test", "https://example.test/?q=1")) {
            assertNull(AddressClient.configured(base))
        }
        assertNotNull(AddressClient.configured("https://example.test/svitlo"))
    }

    @Test fun keepsExplicitRegionAndEscapesSearchInput() = runBlocking {
        val client = AddressClient.configured("https://example.test/svitlo") { uri ->
            assertEquals("/svitlo/v1/streets",uri.path)
            assertTrue(uri.rawQuery.contains("region=kyiv-region&placeId=town%2F42&q="))
            assertTrue(uri.rawQuery.contains("%26group%3D7"))
            """{"items":[{"id":"s1","label":"вул. Тестова"}]}"""
        }!!
        assertEquals(listOf(AddressItem("s1","вул. Тестова")),client.streets("kyiv-region","town/42","Тестова&group=7"))
    }

    @Test fun doesNotInventAGroupForBlankOrAmbiguousResults() = runBlocking {
        var response = """{"groups":[],"nearby":["3.1"]}"""
        val client = AddressClient.configured("https://example.test") { uri ->
            assertEquals("/v1/assignments",uri.path)
            assertEquals("region=kyiv&streetId=s1&houseId=h2",uri.rawQuery)
            response
        }!!
        assertEquals(emptyList<String>(),client.groups("kyiv","s1","h2"))
        response = """{"groups":["4.1","6.2","4.1"]}"""
        assertEquals(listOf("4.1","6.2"),client.groups("kyiv","s1","h2"))
        response = """{"groups":["Unknown"]}"""
        assertTrue(runCatching { client.groups("kyiv","s1","h2") }.isFailure)
    }
}
