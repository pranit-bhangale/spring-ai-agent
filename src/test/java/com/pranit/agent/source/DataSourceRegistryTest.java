package com.pranit.agent.source;

import com.pranit.agent.model.Item;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DataSourceRegistryTest {

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final ContentDataSource.Loader loader = ContentDataSource.defaultLoader();
    private final ContentDataSource.Parser<Item> json = RecordParsers.json(mapper);
    private final ContentDataSource.Parser<Item> csv = RecordParsers.csv();

    private DataSourceRegistry<Item> registry(ExecutorService executor) {
        return new DataSourceRegistry<>(List.of(
                DataSource.Provider.<Item>builder().scheme("file")
                        .creator(loc -> new ContentDataSource<>("file", loc, loader, json)).build(),
                DataSource.Provider.<Item>builder().scheme("csv")
                        .creator(loc -> new ContentDataSource<>("csv", loc, loader, csv)).build(),
                DataSource.Provider.<Item>builder().scheme("inline")
                        .creator(content -> {
                            var parser = content.stripLeading().startsWith("[") || content.stripLeading().startsWith("{") ? json : csv;
                            return new ContentDataSource<>("inline", content, loc -> loc, parser);
                        }).build()
        ), executor);
    }

    @Test
    void resolvesClasspathJsonDataSource() {
        try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
            DataSource<Item> source = registry(exec).resolve("classpath:data/talks.json");
            assertThat(source.load()).isNotEmpty();
            assertThat(source.describe()).contains("talks.json");
        }
    }

    @Test
    void resolvesInlineJsonAndCsv() {
        try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
            var reg = registry(exec);
            assertThat(reg.resolve("[{\"id\":\"t-1\",\"title\":\"Spring AI\"}]").load())
                    .singleElement()
                    .extracting(Item::id).isEqualTo("t-1");
            assertThat(reg.resolve("inline:id,name\n42,Ada\n43,Grace").load())
                    .hasSize(2)
                    .extracting(Item::id).containsExactly("42", "43");
        }
    }

    @Test
    void loadsMultipleSourcesConcurrentlyOnVirtualThreads() {
        CountDownLatch bothStarted = new CountDownLatch(2);
        try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
            var reg = new DataSourceRegistry<>(List.of(
                    DataSource.Provider.<Item>builder().scheme("mock").creator(id -> new DataSource<>() {
                        @Override
                        public List<Item> load() {
                            bothStarted.countDown();
                            try {
                                assertThat(bothStarted.await(5, TimeUnit.SECONDS)).isTrue();
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                throw new RuntimeException(e);
                            }
                            return List.of(Item.builder().id(id).fields(Map.of("source", "mock")).build());
                        }

                        @Override
                        public String describe() {
                            return "mock:" + id;
                        }
                    }).build()
            ), exec);

            var batch = reg.loadParallel("mock:a;mock:b");
            assertThat(batch.items()).extracting(Item::id).containsExactly("a", "b");
            assertThat(batch.description()).isEqualTo("mock:a + mock:b");
        }
    }

    @Test
    void rejectsBlankOrUnknownSpec() {
        try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
            var reg = registry(exec);
            assertThatThrownBy(() -> reg.resolve("  ")).isInstanceOf(DataSource.LoadException.class);
            assertThatThrownBy(() -> reg.resolve("unknown.xyz")).isInstanceOf(DataSource.LoadException.class);
        }
    }
}
