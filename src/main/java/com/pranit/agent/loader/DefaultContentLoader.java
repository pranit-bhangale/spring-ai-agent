package com.pranit.agent.loader;

import com.pranit.agent.exception.DataSourceException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.Objects;

@Component
public class DefaultContentLoader implements ContentLoader {

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    @Override
    public String read(String location) {
        Objects.requireNonNull(location, "location");
        String lower = location.toLowerCase(Locale.ROOT);
        try {
            if (lower.startsWith("classpath:")) {
                try (var in = new ClassPathResource(location.substring("classpath:".length())).getInputStream()) {
                    return new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
            if (lower.startsWith("http://") || lower.startsWith("https://")) {
                var request = HttpRequest.newBuilder(URI.create(location))
                        .timeout(Duration.ofSeconds(30)).GET().build();
                var response = http.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() / 100 != 2) {
                    throw new DataSourceException("HTTP " + response.statusCode() + " from " + location);
                }
                return response.body();
            }
            String path = lower.startsWith("file:") ? location.substring("file:".length()) : location;
            return Files.readString(Path.of(path), StandardCharsets.UTF_8);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DataSourceException("Interrupted while reading " + location, e);
        } catch (IOException | IllegalArgumentException e) {
            throw new DataSourceException("Cannot read " + location + ": " + e.getMessage(), e);
        }
    }
}
