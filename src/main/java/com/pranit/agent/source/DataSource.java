package com.pranit.agent.source;

import lombok.Builder;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Generic abstraction for loading typed records from any backing data store.
 */
public interface DataSource<T> {

    /**
     * Loads all available records from the underlying source.
     */
    List<T> load();

    /**
     * Returns a short human-readable description of this source.
     */
    String describe();

    /**
     * Renders a typed domain record into a prompt-safe textual representation.
     */
    @FunctionalInterface
    interface Renderer<T> {
        String render(T item);
    }

    /**
     * Factory registered under a URI scheme (e.g. {@code file}, {@code csv}, {@code http}, {@code jdbc}).
     */
    @Builder
    record Provider<T>(String scheme, Function<String, DataSource<T>> creator) {
        public Provider {
            if (scheme.isBlank()) throw new IllegalArgumentException("scheme must not be blank");
            Objects.requireNonNull(creator, "creator must not be null");
            scheme = scheme.strip();
        }

        /**
         * Instantiates a {@link DataSource} for the given scheme-stripped locator.
         */
        public DataSource<T> create(String locator) {
            return creator.apply(locator);
        }
    }

    /**
     * Unchecked exception raised when a data source cannot be resolved, read, or parsed.
     */
    class LoadException extends RuntimeException {
        public LoadException(String message) {
            super(message);
        }

        public LoadException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
