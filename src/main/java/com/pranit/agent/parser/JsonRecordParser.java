package com.pranit.agent.parser;

import com.pranit.agent.exception.DataSourceException;
import com.pranit.agent.model.Item;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class JsonRecordParser implements RecordParser {

    private static final TypeReference<LinkedHashMap<String, Object>> MAP_TYPE = new TypeReference<>() {
    };
    private final JsonMapper mapper;

    public JsonRecordParser(JsonMapper mapper) {
        this.mapper = java.util.Objects.requireNonNull(mapper, "mapper");
    }

    @Override
    public List<Item> parse(String content) {
        if (content == null || content.isBlank()) return List.of();
        JsonNode root;
        try {
            root = mapper.readTree(content);
        } catch (RuntimeException e) {
            throw new DataSourceException("Invalid JSON: " + e.getMessage(), e);
        }
        if (root == null || root.isMissingNode() || root.isNull()) return List.of();

        List<Item> items = new ArrayList<>();
        if (root.isArray()) {
            int index = 0;
            for (JsonNode node : root) items.add(toItem(node, index++));
        } else {
            items.add(toItem(root, 0));
        }
        return List.copyOf(items);
    }

    private Item toItem(JsonNode node, int index) {
        Map<String, Object> fields = node.isObject()
                ? mapper.convertValue(node, MAP_TYPE)
                : new LinkedHashMap<>(Map.of("value", node.toString()));
        Object id = fields.get("id");
        return new Item(id != null ? id.toString() : String.valueOf(index), fields);
    }
}