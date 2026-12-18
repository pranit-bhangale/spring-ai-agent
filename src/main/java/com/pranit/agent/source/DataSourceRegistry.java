package com.pranit.agent.source;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Resolves single or multiple {@link DataSource} specs and loads them concurrently on virtual threads.
 */
public final class DataSourceRegistry<T> {

    private final Map<String, DataSource.Provider<T>> providers;
    private final Executor executor;

    public DataSourceRegistry(List<DataSource.Provider<T>> providers, Executor executor) {
        this.providers = providers.stream()
                .collect(Collectors.toUnmodifiableMap(
                        p -> p.scheme().toLowerCase(Locale.ROOT), Function.identity()
                ));
        this.executor = executor;
    }

    /**
     * Resolves and loads one or more semicolon-separated specs in parallel using {@link CompletableFuture}
     * on the configured virtual-thread executor.
     */
    public LoadedBatch<T> loadParallel(String specList) {
        List<DataSource<T>> sources = splitSpecs(specList).stream().map(this::resolve).toList();
        if (sources.isEmpty()) throw new DataSource.LoadException("Data source spec must not be empty");
        if (sources.size() == 1) {
            DataSource<T> single = sources.getFirst();
            return LoadedBatch.<T>builder().description(single.describe()).items(single.load()).build();
        }
        List<CompletableFuture<List<T>>> futures = sources.stream()
                .map(src -> CompletableFuture.supplyAsync(src::load, executor))
                .toList();
        List<T> merged = new ArrayList<>();
        try {
            for (CompletableFuture<List<T>> future : futures) {
                merged.addAll(future.join());
            }
        } catch (CompletionException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (cause instanceof DataSource.LoadException le) throw le;
            throw new DataSource.LoadException("Parallel source load failed: " + cause.getMessage(), cause);
        }
        String description = sources.stream()
                .map(DataSource::describe)
                .collect(Collectors.joining(" + "));
        return LoadedBatch.<T>builder()
                .description(description)
                .items(List.copyOf(merged))
                .build();
    }

    private static List<String> splitSpecs(String raw) {
        String trimmed = raw.strip();
        if (trimmed.startsWith("[")
                || trimmed.startsWith("{")
                || trimmed.toLowerCase(Locale.ROOT).startsWith("inline:")) return List.of(trimmed);
        List<String> parts = new ArrayList<>();
        for (String s : trimmed.split(";")) {
            if (!s.isBlank()) parts.add(s.strip());
        }
        return parts;
    }

    /**
     * Resolves a single URI-style data source spec into a typed {@link DataSource}.
     */
    public DataSource<T> resolve(@Nullable String spec) {
        if (spec == null || spec.isBlank()) throw new DataSource.LoadException("Data source spec must not be empty");
        String trimmed = spec.strip();
        int colon = trimmed.indexOf(':');
        if (colon > 0) {
            String scheme = trimmed.substring(0, colon).toLowerCase(Locale.ROOT);
            DataSource.Provider<T> explicit = providers.get(scheme);
            if (explicit != null) return explicit.create(trimmed.substring(colon + 1).strip());
        }
        return requireProvider(detectScheme(trimmed)).create(trimmed);
    }

    private DataSource.Provider<T> requireProvider(String scheme) {
        DataSource.Provider<T> provider = providers.get(scheme);
        if (provider == null) {
            throw new DataSource.LoadException("No DataSource.Provider registered for scheme: " + scheme);
        }
        return provider;
    }

    private static String detectScheme(String spec) {
        String lower = spec.toLowerCase(Locale.ROOT);
        if (spec.startsWith("[") || spec.startsWith("{")) return "inline";
        if (lower.startsWith("classpath:")) return "file";
        if (lower.endsWith(".csv")) return "csv";
        if (lower.startsWith("http://") || lower.startsWith("https://")) return "http";
        if (lower.endsWith(".json")) return "file";
        throw new DataSource.LoadException("Cannot detect data source type for: " + spec
                + " (supported: file:, classpath:, csv:, http:, jdbc:, inline:)");
    }

    /**
     * Combined description and merged records returned by {@link #loadParallel(String)}.
     */
    @Builder
    public record LoadedBatch<T>(String description, List<T> items) {
    }
}
