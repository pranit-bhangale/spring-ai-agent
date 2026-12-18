package com.pranit.agent.parser;

import com.pranit.agent.model.Item;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CsvRecordParser implements RecordParser {

    /**
     * Minimal RFC 4180 parser: quoted fields, escaped quotes, embedded newlines.
     */
    static List<List<String>> rows(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else quoted = false;
                } else field.append(c);
                continue;
            }
            switch (c) {
                case '"' -> quoted = true;
                case ',' -> {
                    row.add(field.toString());
                    field.setLength(0);
                }
                case '\r' -> {
                }
                case '\n' -> {
                    row.add(field.toString());
                    field.setLength(0);
                    rows.add(row);
                    row = new ArrayList<>();
                }
                default -> field.append(c);
            }
        }
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString());
            rows.add(row);
        }
        return rows;
    }

    @Override
    public List<Item> parse(String content) {
        if (content == null || content.isBlank()) return List.of();
        List<List<String>> rows = rows(content.startsWith("\uFEFF") ? content.substring(1) : content);
        if (rows.size() < 2) return List.of();

        List<String> header = rows.getFirst().stream().map(String::strip).toList();
        List<Item> items = new ArrayList<>();
        int index = 0;
        for (List<String> row : rows.subList(1, rows.size())) {
            if (row.stream().allMatch(String::isBlank)) continue;
            Map<String, Object> fields = new LinkedHashMap<>();
            for (int i = 0; i < header.size(); i++) {
                fields.put(header.get(i), i < row.size() ? row.get(i) : "");
            }
            Object id = fields.get("id");
            String itemId = (id == null || id.toString().isBlank()) ? String.valueOf(index) : id.toString();
            items.add(new Item(itemId, fields));
            index++;
        }
        return List.copyOf(items);
    }
}