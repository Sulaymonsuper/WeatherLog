package ru.kurbanov.weatherlog.data.remote

import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation

/** Проверяем сетевой слой на поддельном сервере (MockWebServer): заголовки, ревизии, ошибки. */
class RemoteObservationsBackendTest {

    private lateinit var server: MockWebServer
    private lateinit var backend: RemoteObservationsBackend

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val client = OkHttpClient.Builder().addInterceptor(AuthInterceptor("secret")).build()
        val api = Retrofit.Builder()
            .baseUrl(server.url("/todo/"))
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ObservationsApi::class.java)
        backend = RemoteObservationsBackend(api, "test-device") { 1_700_000_000L }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun obs(uid: String, text: String = "text $uid") =
        WeatherObservation(text, Intensity.NORMAL, uid = uid, createdAt = 10, changedAt = 20)

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private fun error(code: Int, message: String) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json")
            .setBody("""{"errors":["$message"]}""")

    private fun storageJson(id: String, text: String) =
        """{"id":"$id","payload":{"text":"$text"},"created_at":10,"changed_at":20,"last_updated_by":"x"}"""

    private fun listBody(revision: Long, vararg objects: String) =
        """{"status":"ok","objects":[${objects.joinToString(",")}],"revision":$revision}"""

    private fun objectBody(id: String, revision: Long) =
        """{"status":"ok","object":${storageJson(id, "t")},"revision":$revision}"""

    @Test
    fun `upsert loads the revision first, then sends a PUT with token and revision`() = runBlocking {
        server.enqueue(json(listBody(5)))
        server.enqueue(json(objectBody("a", 6)))

        backend.upsert(obs("a"))

        val get = server.takeRequest()
        assertEquals("GET", get.method)
        assertEquals("/todo/objects", get.path)
        assertEquals("Bearer secret", get.getHeader("Authorization"))

        val put = server.takeRequest()
        assertEquals("PUT", put.method)
        assertEquals("/todo/objects/a", put.path)
        assertEquals("Bearer secret", put.getHeader("Authorization"))
        assertEquals("5", put.getHeader("X-Last-Known-Revision"))
        val body = JsonParser.parseString(put.body.readUtf8()).asJsonObject
        assertEquals("a", body.get("id").asString)
        assertEquals("test-device", body.get("last_updated_by").asString)
    }

    @Test
    fun `revision from a response is used by the next request`() = runBlocking {
        server.enqueue(json(listBody(5)))
        server.enqueue(json(objectBody("a", 6)))
        server.enqueue(json(objectBody("b", 7)))

        backend.upsert(obs("a"))
        backend.upsert(obs("b"))

        server.takeRequest() // GET
        server.takeRequest() // PUT a, revision 5
        assertEquals("6", server.takeRequest().getHeader("X-Last-Known-Revision"))
    }

    @Test
    fun `upsert of an item that is not on the server falls back to POST`() = runBlocking {
        server.enqueue(json(listBody(5)))
        server.enqueue(error(404, "Item not found"))
        server.enqueue(json(objectBody("a", 6)))

        backend.upsert(obs("a"))

        server.takeRequest() // GET
        assertEquals("PUT", server.takeRequest().method)
        val post = server.takeRequest()
        assertEquals("POST", post.method)
        assertEquals("5", post.getHeader("X-Last-Known-Revision"))
    }

    @Test
    fun `unsynchronizedData refreshes the revision and repeats the request`() = runBlocking {
        server.enqueue(json(listBody(5)))
        server.enqueue(error(400, "unsynchronizedData"))
        server.enqueue(json(listBody(7)))
        server.enqueue(json(objectBody("a", 8)))

        backend.upsert(obs("a"))

        server.takeRequest() // GET rev 5
        assertEquals("5", server.takeRequest().getHeader("X-Last-Known-Revision")) // PUT отклонён
        server.takeRequest() // GET rev 7
        val retry = server.takeRequest()
        assertEquals("PUT", retry.method)
        assertEquals("7", retry.getHeader("X-Last-Known-Revision"))
    }

    @Test
    fun `delete of an already deleted item is not an error`() = runBlocking {
        server.enqueue(json(listBody(5)))
        server.enqueue(error(404, "Item not found"))

        backend.delete("gone") // не должно бросить исключение

        server.takeRequest() // GET
        val delete = server.takeRequest()
        assertEquals("DELETE", delete.method)
        assertEquals("/todo/objects/gone", delete.path)
    }

    @Test
    fun `401 becomes a retriable RemoteException that mentions the token`() = runBlocking {
        server.enqueue(error(401, "Unauthorized"))

        var thrown: RemoteException? = null
        try {
            backend.upsert(obs("a"))
        } catch (e: RemoteException) {
            thrown = e
        }

        assertNotNull(thrown)
        assertTrue(thrown!!.retriable)
        assertEquals(401, thrown.code)
        assertTrue(thrown.message!!.contains("backend.token"))
    }

    @Test
    fun `other client errors are not retriable`() = runBlocking {
        server.enqueue(json(listBody(5)))
        server.enqueue(error(422, "bad"))

        var thrown: RemoteException? = null
        try {
            backend.upsert(obs("a"))
        } catch (e: RemoteException) {
            thrown = e
        }

        assertNotNull(thrown)
        assertFalse(thrown!!.retriable)
    }

    @Test
    fun `sync sends local items together with server only ones and returns what the server kept`() = runBlocking {
        server.enqueue(json(listBody(5, storageJson("srv", "from other device"))))
        server.enqueue(
            json(
                """{"status":"ok","revision":6,"results":[
                    {"id":"a","action":"added","object":${storageJson("a", "local")}},
                    {"id":"srv","action":"kept","object":${storageJson("srv", "from other device")}},
                    {"id":"dead","action":"kept","object":null}
                ]}""",
            ),
        )

        val result = backend.sync(listOf(obs("a", "local")))

        server.takeRequest() // GET
        val patch = server.takeRequest()
        assertEquals("PATCH", patch.method)
        assertEquals("5", patch.getHeader("X-Last-Known-Revision"))
        val sentIds = JsonParser.parseString(patch.body.readUtf8()).asJsonObject
            .getAsJsonArray("objects").map { it.asJsonObject.get("id").asString }
        assertEquals(listOf("a", "srv"), sentIds) // чужой объект отправлен обратно, чтобы сервер его не удалил

        assertEquals(listOf("a", "srv"), result.map { it.uid }) // tombstone (object = null) пропущен
        assertEquals("from other device", result.last().text)
    }

    @Test
    fun `sync repeats after unsynchronizedData`() = runBlocking {
        server.enqueue(json(listBody(5)))
        server.enqueue(error(400, "unsynchronizedData"))
        server.enqueue(json(listBody(8)))
        server.enqueue(json("""{"status":"ok","revision":9,"results":[]}"""))

        backend.sync(emptyList())

        server.takeRequest() // GET 5
        server.takeRequest() // PATCH с устаревшей ревизией
        server.takeRequest() // GET 8
        assertEquals("8", server.takeRequest().getHeader("X-Last-Known-Revision"))
    }
}
