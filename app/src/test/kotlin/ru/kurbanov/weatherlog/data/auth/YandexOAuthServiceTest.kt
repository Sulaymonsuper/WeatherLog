package ru.kurbanov.weatherlog.data.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class YandexOAuthServiceTest {

    private fun service(tokenEndpoint: String): YandexOAuthService = YandexOAuthService(
        clientId = "cid",
        redirectUri = "https://oauth.yandex.ru/verification_code",
        authorizeEndpoint = "https://oauth.yandex.ru/authorize",
        tokenEndpoint = tokenEndpoint,
        dispatcher = Dispatchers.IO,
    )

    @Test
    fun `authorization request uses code flow and PKCE with course redirect URI`() {
        val request = service("https://oauth.yandex.ru/token").createAuthRequest()

        assertTrue(request.url.startsWith("https://oauth.yandex.ru/authorize?"))
        assertTrue(request.url.contains("response_type=code"))
        assertTrue(request.url.contains("client_id=cid"))
        assertTrue(request.url.contains("redirect_uri=https%3A%2F%2Foauth.yandex.ru%2Fverification_code"))
        assertTrue(request.url.contains("code_challenge_method=S256"))
        assertTrue(request.url.contains("code_challenge=${YandexOAuthService.codeChallenge(request.codeVerifier)}"))
        assertTrue(request.codeVerifier.length >= 43)
    }

    @Test
    fun `exchange code sends PKCE verifier and returns access token`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"access_token":"tok","expires_in":3600}"""))
        server.start()
        try {
            val token = service(server.url("/token").toString())
                .exchangeCode("kxgn3reejpnayxcx", "verifier")

            assertEquals("tok", token)
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("application/x-www-form-urlencoded", request.getHeader("Content-Type"))
            val body = request.body.readUtf8()
            assertTrue(body.contains("grant_type=authorization_code"))
            assertTrue(body.contains("code=kxgn3reejpnayxcx"))
            assertTrue(body.contains("client_id=cid"))
            assertTrue(body.contains("code_verifier=verifier"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `exchange error is reported with explanation`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid_grant"}"""))
        server.start()
        try {
            val error = assertThrows(IOException::class.java) {
                runBlocking { service(server.url("/token").toString()).exchangeCode("kxgn3reejpnayxcx", "verifier") }
            }
            assertTrue(error.message!!.contains("код подтверждения"))
        } finally {
            server.shutdown()
        }
    }
}
