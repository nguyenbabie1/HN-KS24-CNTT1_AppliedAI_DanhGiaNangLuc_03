package vn.rikkei.helpdesk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import vn.rikkei.helpdesk.ai.HttpChatCompletionClient;
import vn.rikkei.helpdesk.common.BusinessException;

class HttpChatCompletionClientTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void retries429AndSendsChatCompletionsPayload() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<JsonNode> payload = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        AtomicReference<String> method = new AtomicReference<>();
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                payload.set(mapper.readTree(exchange.getRequestBody()));
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                method.set(exchange.getRequestMethod());
                if (calls.incrementAndGet() == 1) {
                    exchange.getResponseHeaders().set("Retry-After", "0");
                    exchange.sendResponseHeaders(429, -1);
                    return;
                }
                byte[] body = """
                        {"choices":[{"message":{"role":"assistant","content":"{}"}}]}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });

        assertEquals("{}", client(3).complete("Danh sách bài viết", "Dữ liệu khách hàng"));
        assertEquals(2, calls.get());
        assertEquals("POST", method.get());
        assertEquals("Bearer test-key", authorization.get());
        JsonNode json = payload.get();
        assertEquals("test-model", json.path("model").asText());
        assertEquals("json_object", json.at("/response_format/type").asText());
        assertEquals("system", json.at("/messages/0/role").asText());
        assertEquals("Danh sách bài viết", json.at("/messages/0/content").asText());
        assertEquals("user", json.at("/messages/1/role").asText());
        assertEquals("Dữ liệu khách hàng", json.at("/messages/1/content").asText());
    }

    @Test
    void timesOutEvenWhenResponseHeadersArriveBeforeTheBody() {
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch headersSent = new CountDownLatch(1);
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, 100);
                headersSent.countDown();
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        });

        try {
            HttpChatCompletionClient client = client(2);
            BusinessException error = assertTimeout(Duration.ofSeconds(4),
                    () -> assertThrows(BusinessException.class, () -> client.complete("system", "user")));
            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatus());
            assertEquals("AI_UNAVAILABLE", error.getCode());
            assertTrue(headersSent.getCount() == 0);
        } finally {
            release.countDown();
        }
    }

    private HttpChatCompletionClient client(long timeoutSeconds) {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
        return new HttpChatCompletionClient(mapper, baseUrl, "test-key", "test-model", timeoutSeconds);
    }
}
