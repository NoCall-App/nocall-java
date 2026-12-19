package io.nocall;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** An error answer of the API. */
public final class NoCallException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final int status;
    private final String code;
    private final String requestId;
    private final transient JsonArray details;
    private final Long retryAfterSeconds;

    NoCallException(int status, JsonObject error, Long retryAfterSeconds) {
        super(text(error, "message", "HTTP " + status));
        this.status = status;
        this.code = text(error, "code", "http_error");
        this.requestId = text(error, "requestId", null);
        JsonElement found = error.get("details");
        this.details = found != null && found.isJsonArray() ? found.getAsJsonArray() : new JsonArray();
        this.retryAfterSeconds = retryAfterSeconds;
    }

    private static String text(JsonObject object, String name, String fallback) {
        JsonElement value = object.get(name);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : fallback;
    }

    public int status() { return status; }

    public String code() { return code; }

    /** Null when the answer did not come from the API. */
    public String requestId() { return requestId; }

    public JsonArray details() { return details; }

    /** Null when the API did not send it. */
    public Long retryAfterSeconds() { return retryAfterSeconds; }
}
