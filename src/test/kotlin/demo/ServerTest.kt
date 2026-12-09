package demo

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.Test
import kotlin.test.assertEquals

class ServerTest {
    @Test
    fun `health endpoints return 200`() {
        val server = startServer(0)
        try {
            val client = HttpClient.newHttpClient()
            for (path in listOf("/", "/health/liveness", "/health/readiness")) {
                val request = HttpRequest.newBuilder(URI("http://localhost:${server.address.port}$path")).build()
                assertEquals(200, client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode(), path)
            }
        } finally {
            server.stop(0)
        }
    }
}
