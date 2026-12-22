package ru.kurbanov.weatherlog.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YandexUserInfoServiceTest {

    @Test
    fun `parses account and scope fields from yandex info response`() {
        val account = parseYandexAccount(
            """{"login":"ivan","id":"100","first_name":"Иван","default_email":"ivan@yandex.ru"}""",
        )
        assertEquals(YandexAccount(id = "100", login = "ivan", hasLoginInfo = true, hasEmail = true), account)
    }

    @Test
    fun `standard fields without scopes are detected`() {
        val account = parseYandexAccount("""{"login":"ivan","id":"100"}""")
        assertEquals(YandexAccount(id = "100", login = "ivan"), account)
        assertFalse(account!!.hasLoginInfo)
        assertFalse(account.hasEmail)
    }

    @Test
    fun `account without id uses login as stable profile id`() {
        val account = YandexAccount(id = null, login = "ivan")
        assertEquals("ivan", account.profileId)
        assertTrue(parseYandexAccount("""{"login":"ivan","id":"100"}""")!!.profileId == "100")
    }

    @Test
    fun `returns null when response is malformed or has no login`() {
        assertNull(parseYandexAccount("not json"))
        assertNull(parseYandexAccount("{}"))
        assertNull(parseYandexAccount("""{"login":null}"""))
    }
}
