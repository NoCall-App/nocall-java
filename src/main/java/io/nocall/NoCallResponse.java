package io.nocall;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Result of a call and its metadata: request id, credits charged and balance. */
public final class NoCallResponse {
    private final JsonElement result;
    private final JsonObject meta;

    NoCallResponse(JsonElement result, JsonObject meta) {
        this.result = result;
        this.meta = meta;
    }

    public JsonElement result() { return result; }

    public JsonObject meta() { return meta; }
}
