package io.nocall;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Client for the NoCall API. It is safe to share between threads. */
public final class NoCall {
    private static final String VERSION = "0.1.0";
    private static final long MAX_WAIT_MILLIS = 30_000;

    private final Gson gson = new Gson();
    private final HttpClient http;
    private final String apiKey;
    private final String baseUrl;
    private final Duration timeout;
    private final int maxRetries;

    private NoCall(Builder builder) {
        if (builder.apiKey == null || builder.apiKey.isEmpty()) {
            throw new IllegalArgumentException("Pass an API key or set NOCALL_API_KEY");
        }
        apiKey = builder.apiKey;
        baseUrl = builder.baseUrl.replaceAll("/+$", "");
        timeout = builder.timeout;
        maxRetries = builder.maxRetries;
        http = HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    /** Reads the key from NOCALL_API_KEY. */
    public static NoCall fromEnv() { return builder().build(); }

    public static NoCall create(String apiKey) { return builder().apiKey(apiKey).build(); }

    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private String apiKey = System.getenv("NOCALL_API_KEY");
        private String baseUrl = "https://api.nocall.io";
        private Duration timeout = Duration.ofSeconds(30);
        private int maxRetries = 2;

        private Builder() {}

        public Builder apiKey(String value) { apiKey = value; return this; }

        public Builder baseUrl(String value) { baseUrl = value; return this; }

        public Builder timeout(Duration value) { timeout = value; return this; }

        public Builder maxRetries(int value) { maxRetries = value; return this; }

        public NoCall build() { return new NoCall(this); }
    }

    /** Runs any tool, for example {@code call("sms-check", Map.of("message", text, "country", "GB"))}. */
    public NoCallResponse call(String tool, Map<String, ?> input) throws IOException, InterruptedException {
        return call(tool, input, UUID.randomUUID().toString());
    }

    /** Same, with your own idempotency key. */
    public NoCallResponse call(String tool, Map<String, ?> input, String idempotencyKey) throws IOException, InterruptedException {
        if (!tool.matches("[a-z0-9-]+")) throw new IllegalArgumentException("Invalid tool: " + tool);
        NoCallResponse response = request("/v2/" + tool, input, idempotencyKey);
        return new NoCallResponse(response.result().getAsJsonObject().get("result"), response.meta());
    }

    /** Who is calling: risk, reports and verified business of a number. */
    public NoCallResponse whoCalls(String phone, String country) throws IOException, InterruptedException {
        return call("who-calls", Map.of("phone", phone, "country", country));
    }

    /** Up to 50 inputs with phone and country. Each item has its own data or error. */
    public NoCallResponse bulk(String product, List<? extends Map<String, ?>> inputs) throws IOException, InterruptedException {
        return request("/v1/data/bulk-lookups", Map.of("product", product, "inputs", inputs), UUID.randomUUID().toString());
    }

    /** Credits and key status. Free. */
    public NoCallResponse account() throws IOException, InterruptedException {
        return request("/v1/data/account", null, null);
    }

    private NoCallResponse request(String path, Map<String, ?> body, String idempotencyKey) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
            .timeout(timeout)
            .header("Authorization", "Bearer " + apiKey)
            .header("Accept", "application/json")
            .header("User-Agent", "nocall-java/" + VERSION);
        if (body != null) {
            // The key stays the same in every retry, so a lookup is never charged twice.
            builder.header("Content-Type", "application/json").header("Idempotency-Key", idempotencyKey)
                .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body)));
        }
        HttpRequest request = builder.build();
        for (int attempt = 0; ; attempt++) {
            long wait = 500L << attempt;
            HttpResponse<String> response;
            try {
                response = http.send(request, HttpResponse.BodyHandlers.ofString());
            } catch (IOException error) {
                if (attempt >= maxRetries) throw error;
                Thread.sleep(wait);
                continue;
            }
            int status = response.statusCode();
            JsonObject json = parse(response.body());
            if (status >= 200 && status < 300 && json != null) {
                JsonElement meta = json.get("meta");
                return new NoCallResponse(json.get("data"), meta != null && meta.isJsonObject() ? meta.getAsJsonObject() : new JsonObject());
            }
            Long retryAfter = response.headers().firstValue("Retry-After").filter(v -> v.matches("\\d{1,9}")).map(Long::valueOf).orElse(null);
            if (retryAfter != null) wait = retryAfter * 1000;
            boolean retryable = status >= 500 || ((status == 409 || status == 429) && retryAfter != null);
            if (!retryable || attempt >= maxRetries || wait > MAX_WAIT_MILLIS) throw new NoCallException(status, error(json), retryAfter);
            Thread.sleep(wait);
        }
    }

    private static JsonObject error(JsonObject body) {
        JsonElement error = body == null ? null : body.get("error");
        return error != null && error.isJsonObject() ? error.getAsJsonObject() : new JsonObject();
    }

    private static JsonObject parse(String text) {
        try {
            JsonElement json = JsonParser.parseString(text);
            return json.isJsonObject() ? json.getAsJsonObject() : null;
        } catch (JsonParseException error) {
            return null;
        }
    }
}
