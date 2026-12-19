package io.nocall;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NoCallTest {
    private static final String OK = "{\"data\":{\"tool\":\"who-calls\",\"result\":{\"found\":true}},\"meta\":{\"unitsCharged\":1}}";

    private final Queue<String[]> answers = new ArrayDeque<>();
    private final List<String[]> seen = new ArrayList<>();
    private HttpServer server;
    private NoCall client;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            seen.add(new String[] {exchange.getRequestMethod() + " " + exchange.getRequestURI(),
                exchange.getRequestHeaders().getFirst("Authorization"), exchange.getRequestHeaders().getFirst("Idempotency-Key"), body});
            String[] answer = answers.remove();
            if (answer[1] != null) exchange.getResponseHeaders().set("Retry-After", answer[1]);
            byte[] bytes = answer[2].getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(Integer.parseInt(answer[0]), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        client = NoCall.builder().apiKey("test-key").baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build();
    }

    @AfterEach
    void stop() { server.stop(0); }

    private void answer(int status, String retryAfter, String body) { answers.add(new String[] {"" + status, retryAfter, body}); }

    @Test
    void sendsTheLookup() throws Exception {
        answer(200, null, OK);
        NoCallResponse response = client.whoCalls("+12025550123", "US");
        assertEquals(true, response.result().getAsJsonObject().get("found").getAsBoolean());
        assertEquals(1, response.meta().get("unitsCharged").getAsInt());
        assertEquals("POST /v2/who-calls", seen.get(0)[0]);
        assertEquals("Bearer test-key", seen.get(0)[1]);
        assertEquals(Map.of("phone", "+12025550123", "country", "US"), new com.google.gson.Gson().fromJson(seen.get(0)[3], Map.class));
    }

    @Test
    void retryKeepsTheIdempotencyKey() throws Exception {
        answer(503, "0", "{\"error\":{\"code\":\"tool_warming\"}}");
        answer(200, null, OK);
        client.whoCalls("+12025550123", "US");
        assertEquals(2, seen.size());
        assertEquals(36, seen.get(0)[2].length());
        assertEquals(seen.get(0)[2], seen.get(1)[2]);
    }

    @Test
    void errorsAreNotRetried() {
        answer(422, null, "{\"error\":{\"code\":\"invalid_phone\",\"message\":\"Bad phone\",\"requestId\":\"r2\"}}");
        NoCallException error = assertThrows(NoCallException.class, () -> client.whoCalls("x", "US"));
        assertEquals("422 invalid_phone r2 Bad phone", error.status() + " " + error.code() + " " + error.requestId() + " " + error.getMessage());
        answer(429, "90000", "{\"error\":{\"code\":\"quota_exceeded\"}}");
        assertEquals(90000L, assertThrows(NoCallException.class, () -> client.whoCalls("x", "US")).retryAfterSeconds());
        assertEquals(2, seen.size());
    }

    @Test
    void bulkAccountAndToolNames() throws Exception {
        answer(200, null, "{\"data\":{\"items\":[]},\"meta\":{}}");
        answer(200, null, "{\"data\":{\"key\":{}},\"meta\":{}}");
        assertEquals("{\"items\":[]}", client.bulk("phone-risk", List.of(Map.of("phone", "+12025550123"))).result().toString());
        assertEquals("{\"key\":{}}", client.account().result().toString());
        assertEquals("POST /v1/data/bulk-lookups", seen.get(0)[0]);
        assertEquals("GET /v1/data/account", seen.get(1)[0]);
        assertThrows(IllegalArgumentException.class, () -> client.call("../v1/data/account", Map.of()));
    }
}
