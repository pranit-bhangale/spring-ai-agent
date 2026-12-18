package com.pranit.agent.model;

import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

public record Item(String id, Map<String, @Nullable Object> fields) {

    public Item {
        Objects.requireNonNull(id, "id");
        fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
    }

    public String toPrompt() {
        return fields.entrySet()
                .stream()
                .map(e -> e.getKey() + ": " + Objects.toString(e.getValue(), ""))
                .collect(Collectors.joining("\n"));
    }
}
