package com.pranit.agent.source;

import com.pranit.agent.model.Item;

import java.util.Objects;
import java.util.function.Function;

public record DataSourceProvider(String scheme, Function<String, DataSource<Item>> creator) {
    public DataSourceProvider {
        Objects.requireNonNull(scheme);
        Objects.requireNonNull(creator);
    }

    public DataSource<Item> create(String locator) {
        return creator.apply(locator);
    }
}