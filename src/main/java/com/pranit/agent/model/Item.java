package com.pranit.agent.model;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Generic schema-less data record loaded from JSON, CSV, HTTP, JDBC, or inline sources. */
@Builder
public record Item(String id, Map<String, @Nullable Object> fields) {

    public Item {
        Objects.requireNonNull(id, "id must not be null");
        fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
    }
}
