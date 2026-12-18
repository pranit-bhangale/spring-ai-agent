package com.pranit.agent.source;

import com.pranit.agent.exception.DataSourceException;
import com.pranit.agent.model.Item;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public final class DataSourceFactory {

    private final Map<String, DataSourceProvider> providers;

    public DataSourceFactory(List<DataSourceProvider> providers) {
        this.providers = providers.stream().collect(Collectors.toUnmodifiableMap(
                p -> p.scheme().toLowerCase(Locale.ROOT), Function.identity()));
    }

    private static String detectScheme(String s) {
        String lower = s.toLowerCase(Locale.ROOT);
        if (s.startsWith("[") || s.startsWith("{")) return "inline";
        if (lower.endsWith(".csv")) return "csv";
        if (lower.startsWith("http://") || lower.startsWith("https://")) return "http";
        if (lower.endsWith(".json")) return "file";
        throw new DataSourceException("Cannot detect data source type for: " + s
                + " (use file:, csv:, http:, jdbc: or inline:)");
    }

    public DataSource<Item> create(@Nullable String spec) {
        if (spec == null || spec.isBlank()) throw new DataSourceException("--data must not be empty");
        String s = spec.strip();

        int colon = s.indexOf(':');
        if (colon > 0) {
            DataSourceProvider explicit = providers.get(s.substring(0, colon).toLowerCase(Locale.ROOT));
            if (explicit != null) return explicit.create(s.substring(colon + 1).strip());
        }
        return provider(detectScheme(s)).create(s);
    }

    private DataSourceProvider provider(String scheme) {
        DataSourceProvider p = providers.get(scheme);
        if (p == null) throw new DataSourceException("No provider registered for scheme: " + scheme);
        return p;
    }
}
