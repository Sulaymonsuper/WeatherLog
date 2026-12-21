package ru.kurbanov.weatherlog.data.remote

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthInterceptorTest {

    private fun authorizationHeaderFor(interceptor: AuthInterceptor): String? = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("ok"))
        server.start()
        try {
            val client = OkHttpClient.Builder()
                .addInterceptor(interceptor)
                .build()
            client.newCall(Request.Builder().url(server.url("/objects")).build()).execute().close()
            server.takeRequest().getHeader("Authorization")
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `sends OAuth scheme from the authorization provider`() {
        val header = authorizationHeaderFor(AuthInterceptor { "OAuth yandex-token" })

        assertEquals("OAuth yandex-token", header)
    }

    @Test
    fun `legacy token constructor sends Bearer`() {
        val header = authorizationHeaderFor(AuthInterceptor("secret"))

        assertEquals("Bearer secret", header)
    }

    @Test
    fun `omits Authorization when provider returns null`() {
        val header = authorizationHeaderFor(AuthInterceptor { null })

        assertNull(header)
    }
}
