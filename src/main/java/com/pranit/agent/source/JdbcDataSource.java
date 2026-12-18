package com.pranit.agent.source;

import com.pranit.agent.config.AgentProperties;
import com.pranit.agent.model.Item;
import org.jspecify.annotations.Nullable;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/**
 * Read-only JDBC {@link DataSource} restricting queries to a single {@code SELECT} statement.
 */
public final class JdbcDataSource implements DataSource<Item> {

    private static final String QUERY_MARKER = "?query=";

    private final String url;
    private final String sql;
    private final @Nullable String username;
    private final @Nullable String password;
    private final int maxRows;

    public JdbcDataSource(String url, String sql, @Nullable String username, @Nullable String password, int maxRows) {
        this.url = Objects.requireNonNull(url);
        this.sql = requireReadOnly(sql);
        this.username = username;
        this.password = password;
        this.maxRows = maxRows;
    }

    private static String requireReadOnly(String sql) {
        String normalized = sql.strip().toLowerCase(Locale.ROOT);
        if (!normalized.startsWith("select") || normalized.contains(";")) {
            throw new LoadException("Only a single SELECT statement is allowed");
        }
        return sql.strip();
    }

    /**
     * Creates a {@link JdbcDataSource} from a locator shaped like {@code <url>?query=SELECT ...}.
     */
    public static JdbcDataSource fromLocator(String locator, AgentProperties.DataSourceSettings settings) {
        int idx = locator.indexOf(QUERY_MARKER);
        if (idx < 0) throw new LoadException("JDBC source must look like jdbc:<url>?query=<SELECT ...>");
        return new JdbcDataSource(
                "jdbc:" + locator.substring(0, idx),
                locator.substring(idx + QUERY_MARKER.length()).strip(),
                settings.jdbc().username(),
                settings.jdbc().password(),
                settings.maxRows()
        );
    }

    @Override
    public List<Item> load() {
        Properties credentials = new Properties();
        if (username != null) credentials.setProperty("user", username);
        if (password != null) credentials.setProperty("password", password);
        try (var connection = DriverManager.getConnection(url, credentials);
             var statement = connection.createStatement()) {
            connection.setReadOnly(true);
            statement.setMaxRows(maxRows);
            try (var rs = statement.executeQuery(sql)) {
                var meta = rs.getMetaData();
                List<Item> items = new ArrayList<>();
                int index = 1;
                while (rs.next()) {
                    Map<String, @Nullable Object> fields = new LinkedHashMap<>();
                    for (int col = 1; col <= meta.getColumnCount(); col++) {
                        fields.put(meta.getColumnLabel(col), rs.getObject(col));
                    }
                    Object id = fields.get("id");
                    items.add(Item.builder()
                            .id(id != null ? id.toString() : String.valueOf(index++))
                            .fields(fields)
                            .build());
                }
                return List.copyOf(items);
            }
        } catch (SQLException e) {
            throw new LoadException("JDBC load failed: " + e.getMessage(), e);
        }
    }

    @Override
    public String describe() {
        return "jdbc -> " + url;
    }
}
