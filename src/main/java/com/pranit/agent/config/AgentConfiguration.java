package com.pranit.agent.config;

import com.pranit.agent.model.Item;
import com.pranit.agent.source.ContentDataSource;
import com.pranit.agent.source.DataSource;
import com.pranit.agent.source.DataSourceRegistry;
import com.pranit.agent.source.JdbcDataSource;
import com.pranit.agent.source.RecordParsers;
import com.pranit.agent.workflow.SimultaneousWorkflowStrategy;
import com.pranit.agent.workflow.StageAgents;
import com.pranit.agent.workflow.StagedWorkflowStrategy;
import com.pranit.agent.workflow.WorkflowLogger;
import com.pranit.agent.workflow.WorkflowOrchestrator;
import com.pranit.agent.workflow.WorkflowStrategy;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.agent.checkpoint.CheckpointFeature;
import org.springframework.ai.agent.checkpoint.CheckpointStore;
import org.springframework.ai.agent.checkpoint.FileCheckpointStore;
import org.springframework.ai.agent.checkpoint.InMemoryCheckpointStore;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/**
 * Wires virtual threads, checkpointing, generic data source providers, strategies, and orchestrator.
 */
@Configuration
public class AgentConfiguration {

    @Bean(destroyMethod = "close")
    ExecutorService virtualExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    @Bean
    @ConditionalOnMissingBean
    @Nullable CheckpointStore checkpointStore(AgentProperties props) {
        return switch (props.checkpoint().type()) {
            case FILE ->
                    new FileCheckpointStore(Path.of(props.checkpoint().dir()).toAbsolutePath().normalize().toFile());
            case MEMORY -> new InMemoryCheckpointStore();
            case NONE -> null;
        };
    }

    @Bean
    @Nullable CheckpointFeature checkpointFeature(ObjectProvider<CheckpointStore> storeProvider) {
        CheckpointStore store = storeProvider.getIfAvailable();
        return store != null ? new CheckpointFeature(store) : null;
    }

    @Bean
    WorkflowLogger workflowLogger() {
        return new WorkflowLogger();
    }

    @Bean
    DataSource.Renderer<Item> itemRenderer() {
        return item -> "[id=" + item.id() + "] " + item.fields()
                .entrySet()
                .stream()
                .map(e -> e.getKey() + ": " + Objects.toString(e.getValue(), ""))
                .collect(Collectors.joining(" | "));
    }

    @Bean
    DataSourceRegistry<Item> itemDataSourceRegistry(JsonMapper mapper, AgentProperties props, ExecutorService virtualExecutor) {
        var loader = ContentDataSource.defaultLoader();
        var json = RecordParsers.json(mapper);
        var csv = RecordParsers.csv();
        List<DataSource.Provider<Item>> providers = List.of(
                DataSource.Provider.<Item>builder().scheme("file")
                        .creator(loc -> new ContentDataSource<>("file", loc, loader, json)).build(),
                DataSource.Provider.<Item>builder().scheme("csv")
                        .creator(loc -> new ContentDataSource<>("csv", loc, loader, csv)).build(),
                DataSource.Provider.<Item>builder().scheme("http")
                        .creator(loc -> new ContentDataSource<>("http", loc, loader, json)).build(),
                DataSource.Provider.<Item>builder().scheme("inline")
                        .creator(content -> {
                            String trimmed = content.stripLeading();
                            var parser = (trimmed.startsWith("[") || trimmed.startsWith("{")) ? json : csv;
                            return new ContentDataSource<>("inline", content, loc -> loc, parser);
                        }).build(),
                DataSource.Provider.<Item>builder().scheme("jdbc")
                        .creator(loc -> JdbcDataSource.fromLocator(loc, props.dataSource())).build()
        );
        return new DataSourceRegistry<>(providers, virtualExecutor);
    }

    @Bean
    WorkflowStrategy<Item> stagedWorkflowStrategy(
            DataSource.Renderer<Item> renderer, ChatClient.Builder chatClientBuilder, AgentProperties props,
            ObjectProvider<CheckpointFeature> checkpointProvider, WorkflowLogger logger
    ) {
        return new StagedWorkflowStrategy<>(renderer, roles ->
                StageAgents.fromChatClient(chatClientBuilder, roles),
                props, checkpointProvider.getIfAvailable(), logger
        );
    }

    @Bean
    WorkflowStrategy<Item> simultaneousWorkflowStrategy(
            DataSource.Renderer<Item> renderer, ChatClient.Builder chatClientBuilder, AgentProperties props,
            ObjectProvider<CheckpointFeature> checkpointProvider, WorkflowLogger logger
    ) {
        return new SimultaneousWorkflowStrategy<>(renderer, roles ->
                StageAgents.fromChatClient(chatClientBuilder, roles),
                props, checkpointProvider.getIfAvailable(), logger
        );
    }

    @Bean
    WorkflowOrchestrator<Item> workflowOrchestrator(
            List<WorkflowStrategy<Item>> strategies,
            ObjectProvider<CheckpointStore> storeProvider,
            ExecutorService virtualExecutor
    ) {
        return new WorkflowOrchestrator<>(strategies, storeProvider.getIfAvailable(), virtualExecutor);
    }
}
