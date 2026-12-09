package demo

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress

fun startServer(port: Int): HttpServer {
    val server = HttpServer.create(InetSocketAddress(port), 0)
    server.createContext("/") { respond(it, "Hello from oss-demo-app\n") }
    server.createContext("/health/liveness") { respond(it, "OK\n") }
    server.createContext("/health/readiness") { respond(it, "OK\n") }
    server.start()
    return server
}

private fun respond(exchange: HttpExchange, body: String) {
    val bytes = body.toByteArray()
    exchange.sendResponseHeaders(200, bytes.size.toLong())
    exchange.responseBody.use { it.write(bytes) }
}

fun main() {
    val port = System.getenv("PORT")?.toInt() ?: 8080
    startServer(port)
    println("oss-demo-app listening on port $port")
}
