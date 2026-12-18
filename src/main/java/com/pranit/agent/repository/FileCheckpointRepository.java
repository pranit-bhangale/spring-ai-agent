package com.pranit.agent.repository;

import com.pranit.agent.config.PipelineProperties;
import com.pranit.agent.exception.DataSourceException;
import com.pranit.agent.model.Verdict;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

@Component
public class FileCheckpointRepository implements CheckpointRepository {

    private final Path root;
    private final JsonMapper mapper;

    public FileCheckpointRepository(PipelineProperties props, JsonMapper mapper) {
        this.root = Path.of(props.checkpointDir()).toAbsolutePath().normalize();
        this.mapper = mapper;
    }

    private static String safe(String value) {
        return value.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    @Override
    public void save(String runId, Verdict verdict) {
        Path file = file(runId, verdict.itemId());
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, mapper.writeValueAsString(verdict), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DataSourceException("Cannot write checkpoint " + file, e);
        }
    }

    @Override
    public Optional<Verdict> find(String runId, String itemId) {
        Path file = file(runId, itemId);
        if (!Files.isRegularFile(file)) return Optional.empty();
        try {
            return Optional.of(mapper.readValue(Files.readString(file, StandardCharsets.UTF_8), Verdict.class));
        } catch (IOException e) {
            throw new DataSourceException("Cannot read checkpoint " + file, e);
        }
    }

    @Override
    public void delete(String runId, String itemId) {
        try {
            Files.deleteIfExists(file(runId, itemId));
        } catch (IOException e) {
            throw new DataSourceException("Cannot delete checkpoint for " + itemId, e);
        }
    }

    private Path file(String runId, String itemId) {
        return root.resolve(safe(runId)).resolve(safe(itemId) + ".json");
    }
}