package com.pranit.agent.source;

import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Generic {@link DataSource} composing a {@link Loader} and a {@link Parser} for file, classpath, HTTP, and inline inputs. */
public final class ContentDataSource<T> implements DataSource<T> {

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final String kind;
    private final String location;
    private final Loader loader;
    private final Parser<T> parser;

    public ContentDataSource(String kind, String location, Loader loader, Parser<T> parser) {
        this.kind = Objects.requireNonNull(kind);
        this.location = Objects.requireNonNull(location);
        this.loader = Objects.requireNonNull(loader);
        this.parser = Objects.requireNonNull(parser);
    }

    @Override
    public List<T> load() {
        return parser.parse(loader.read(location));
    }

    @Override
    public String describe() {
        return kind + " -> " + ("inline".equals(kind) ? "<inline content>" : location);
    }

    /** Returns the default loader supporting {@code classpath:}, {@code http(s):}, {@code file:}, and local paths. */
    public static Loader defaultLoader() {
        return location -> {
            String lower = location.toLowerCase(Locale.ROOT);
            try {
                if (lower.startsWith("classpath:")) {
                    String resourcePath = location.substring("classpath:".length());
                    try (var in = new ClassPathResource(resourcePath).getInputStream()) {
                        return new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    }
                }
                if (lower.startsWith("http://") || lower.startsWith("https://")) {
                    var request = HttpRequest.newBuilder(URI.create(location))
                            .timeout(Duration.ofSeconds(30)).GET().build();
                    var response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
                    if (response.statusCode() / 100 != 2) {
                        throw new LoadException("HTTP " + response.statusCode() + " from " + location);
                    }
                    return response.body();
                }
                String path = lower.startsWith("file:") ? location.substring("file:".length()) : location;
                return Files.readString(Path.of(path), StandardCharsets.UTF_8);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new LoadException("Interrupted while reading " + location, e);
            } catch (IOException | IllegalArgumentException e) {
                throw new LoadException("Cannot read " + location + ": " + e.getMessage(), e);
            }
        };
    }

    /** Reads raw text from a source location. */
    @FunctionalInterface
    public interface Loader {
        String read(String location);
    }

    /** Parses raw text into typed domain records. */
    @FunctionalInterface
    public interface Parser<T> {
        List<T> parse(String content);
    }
}
