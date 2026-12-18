package com.pranit.agent.json;

import tools.jackson.databind.json.JsonMapper;

public final class JsonSupport {

    private static final JsonMapper MAPPER = JsonMapper.shared();

    private JsonSupport() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated.");
    }

    public static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception ex) {
            throw new JsonSerializationException(
                    "Failed to serialize response payload.", ex
            );
        }
    }

    public static <T> T fromJson(String json, Class<T> type) {
        try {
            return MAPPER.readValue(json, type);
        } catch (Exception ex) {
            throw new JsonSerializationException(
                    "Failed to deserialize JSON payload.", ex
            );
        }
    }

    public static JsonMapper mapper() {
        return MAPPER;
    }

    public static final class JsonSerializationException extends RuntimeException {

        public JsonSerializationException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}