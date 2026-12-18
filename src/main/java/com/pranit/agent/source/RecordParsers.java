package com.pranit.agent.source;

import com.pranit.agent.model.Item;
import com.pranit.agent.source.ContentDataSource.Parser;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Provides JSON and RFC-4180 CSV {@link Parser} implementations producing generic {@link Item} records.
 */
public final class RecordParsers {

    private static final TypeReference<List<Map<String, @Nullable Object>>> LIST_OF_MAPS = new TypeReference<>() {
    };
    private static final TypeReference<Map<String, @Nullable Object>> SINGLE_MAP = new TypeReference<>() {
    };

    private RecordParsers() {
    }

    /**
     * Returns a JSON parser handling either a JSON array or a single JSON object.
     */
    public static Parser<Item> json(JsonMapper mapper) {
        return content -> {
            if (content.isBlank()) return List.of();
            String trimmed = content.stripLeading();
            try {
                List<Map<String, @Nullable Object>> rows;
                if (trimmed.startsWith("[")) {
                    rows = mapper.readValue(trimmed, LIST_OF_MAPS);
                } else if (trimmed.startsWith("{")) {
                    rows = List.of(mapper.readValue(trimmed, SINGLE_MAP));
                } else {
                    throw new DataSource.LoadException("Expected JSON array or object");
                }
                List<Item> items = new ArrayList<>(rows.size());
                for (int i = 0; i < rows.size(); i++) {
                    Map<String, @Nullable Object> row = new LinkedHashMap<>(rows.get(i));
                    Object rawId = row.get("id");
                    items.add(Item.builder()
                            .id(rawId != null ? rawId.toString() : String.valueOf(i + 1))
                            .fields(row)
                            .build());
                }
                return List.copyOf(items);
            } catch (DataSource.LoadException e) {
                throw e;
            } catch (RuntimeException e) {
                throw new DataSource.LoadException("Invalid JSON input: " + e.getMessage(), e);
            }
        };
    }

    /**
     * Returns a lightweight CSV parser supporting quoted fields and header rows.
     */
    public static Parser<Item> csv() {
        return content -> {
            if (content.isBlank()) return List.of();
            List<List<String>> rows = parseCsvRows(content);
            if (rows.size() < 2) return List.of();
            List<String> headers = rows.getFirst();
            List<Item> items = new ArrayList<>(rows.size() - 1);
            for (int i = 1; i < rows.size(); i++) {
                List<String> values = rows.get(i);
                Map<String, @Nullable Object> fields = new LinkedHashMap<>();
                for (int col = 0; col < headers.size(); col++) {
                    fields.put(headers.get(col).strip(), col < values.size() ? values.get(col) : "");
                }
                Object rawId = fields.get("id");
                String id = (rawId != null && !rawId.toString().isBlank()) ? rawId.toString() : String.valueOf(i);
                items.add(Item.builder().id(id).fields(fields).build());
            }
            return List.copyOf(items);
        };
    }

    private static List<List<String>> parseCsvRows(String input) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (inQuotes) {
                if (c == '"' && i + 1 < input.length() && input.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else if (c == '"') {
                    inQuotes = false;
                } else {
                    cell.append(c);
                }
            } else {
                switch (c) {
                    case '"' -> inQuotes = true;
                    case ',' -> {
                        row.add(cell.toString());
                        cell.setLength(0);
                    }
                    case '\r' -> {
                        // ignore CR
                    }
                    case '\n' -> {
                        row.add(cell.toString());
                        cell.setLength(0);
                        if (row.stream().anyMatch(s -> !s.isBlank())) rows.add(row);
                        row = new ArrayList<>();
                    }
                    default -> cell.append(c);
                }
            }
        }
        row.add(cell.toString());
        if (row.stream().anyMatch(s -> !s.isBlank())) rows.add(row);
        return rows;
    }
}
