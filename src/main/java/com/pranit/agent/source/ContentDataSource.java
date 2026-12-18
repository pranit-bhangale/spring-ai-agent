package com.pranit.agent.source;

import com.pranit.agent.loader.ContentLoader;
import com.pranit.agent.model.Item;
import com.pranit.agent.parser.RecordParser;

import java.util.List;
import java.util.Objects;

/**
 * Composes a ContentLoader and a RecordParser, so file, CSV, REST and inline need no extra classes.
 */
public final class ContentDataSource implements DataSource<Item> {

    private final String kind;
    private final String location;
    private final ContentLoader loader;
    private final RecordParser parser;

    public ContentDataSource(String kind, String location, ContentLoader loader, RecordParser parser) {
        this.kind = Objects.requireNonNull(kind);
        this.location = Objects.requireNonNull(location);
        this.loader = Objects.requireNonNull(loader);
        this.parser = Objects.requireNonNull(parser);
    }

    @Override
    public List<Item> load() {
        return parser.parse(loader.read(location));
    }

    @Override
    public String describe() {
        String shown = "inline".equals(kind) ? "<inline content>" : location;
        return kind + " -> " + shown;
    }
}