package ru.kurbanov.weatherlog.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class YandexUserInfoServiceTest {

    @Test
    fun `parses account from yandex info response`() {
        assertEquals(
            YandexAccount(id = "100", login = "ivan", clientId = "app-client"),
            parseYandexAccount(
                """{"login":"ivan","id":"100","client_id":"app-client","default_email":"ivan@yandex.ru"}""",
            ),
        )
    }

    @Test
    fun `numeric yandex id is detected separately from string id`() {
        val account = parseYandexAccount("""{"login":"ivan","id":100,"client_id":"app-client"}""")
        assertEquals("100", account!!.id)
        assertFalse(account.idIsString)
    }

    @Test
    fun `account without id uses login as stable profile id`() {
        assertEquals("ivan", YandexAccount(id = null, login = "ivan").profileId)
    }

    @Test
    fun `returns null when response is malformed or has no login`() {
        assertNull(parseYandexAccount("not json"))
        assertNull(parseYandexAccount("{}"))
        assertNull(parseYandexAccount("""{"login":null}"""))
    }
}
