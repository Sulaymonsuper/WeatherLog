package ru.kurbanov.weatherlog.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthorizationProviderTest {

    @Test
    fun `prefers yandex oauth token over backend bearer`() {
        val provider = AuthorizationProvider(
            yandexToken = { "yandex-token" },
            backendToken = "backend-token",
        )

        assertEquals("OAuth yandex-token", provider.header())
    }

    @Test
    fun `falls back to backend bearer token`() {
        val provider = AuthorizationProvider(
            yandexToken = { null },
            backendToken = "backend-token",
        )

        assertEquals("Bearer backend-token", provider.header())
    }

    @Test
    fun `blank tokens give no authorization header`() {
        val provider = AuthorizationProvider(
            yandexToken = { "  " },
            backendToken = "  ",
        )

        assertNull(provider.header())
    }
}
