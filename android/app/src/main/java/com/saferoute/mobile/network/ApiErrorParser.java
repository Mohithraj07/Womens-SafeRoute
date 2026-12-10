package com.saferoute.mobile.network;

import com.google.gson.Gson;

import java.io.IOException;

import okhttp3.ResponseBody;
import retrofit2.Response;

public final class ApiErrorParser {

    private static final Gson GSON = new Gson();

    private ApiErrorParser() {
    }

    public static String extractMessage(Response<?> response, String fallbackPrefix) {
        ResponseBody errorBody = response.errorBody();
        if (errorBody != null) {
            try {
                String raw = errorBody.string();
                AuthModels.ApiEnvelope<?> envelope = GSON.fromJson(raw, AuthModels.ApiEnvelope.class);
                if (envelope != null && envelope.message != null && !envelope.message.isBlank()) {
                    return envelope.message;
                }
            } catch (IOException | RuntimeException ignored) {
                // Fall back to HTTP status message below
            }
        }
        return fallbackPrefix + " (HTTP " + response.code() + ")";
    }
}
