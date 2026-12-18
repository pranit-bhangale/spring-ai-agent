package com.pranit.agent.source;

import com.pranit.agent.config.PipelineProperties;
import com.pranit.agent.exception.DataSourceException;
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

public final class JdbcDataSource implements DataSource<Item> {

    private static final String QUERY_MARKER = "?query=";

    private final String url;
    private final String sql;
    private final @Nullable String username;
    private final @Nullable String password;
    private final int maxRows;

    public JdbcDataSource(String url, String sql, @Nullable String username,
                          @Nullable String password, int maxRows) {
        this.url = Objects.requireNonNull(url);
        this.sql = requireReadOnly(Objects.requireNonNull(sql));
        this.username = username;
        this.password = password;
        this.maxRows = maxRows;
    }

    /**
     * locator example: mysql://localhost/mydb?query=SELECT * FROM tickets
     */
    public static JdbcDataSource fromLocator(String locator, PipelineProperties props) {
        int idx = locator.indexOf(QUERY_MARKER);
        if (idx < 0) throw new DataSourceException("JDBC source must look like jdbc:<url>?query=<SELECT ...>");
        return new JdbcDataSource("jdbc:" + locator.substring(0, idx),
                locator.substring(idx + QUERY_MARKER.length()).strip(),
                props.jdbcUsername(), props.jdbcPassword(), props.maxRows());
    }

    private static String requireReadOnly(String sql) {
        String normalized = sql.strip().toLowerCase(Locale.ROOT);
        if (!normalized.startsWith("select") || normalized.contains(";")) {
            throw new DataSourceException("Only a single SELECT statement is allowed");
        }
        return sql.strip();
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
                int index = 0;
                while (rs.next()) {
                    Map<String, Object> fields = new LinkedHashMap<>();
                    for (int col = 1; col <= meta.getColumnCount(); col++) {
                        fields.put(meta.getColumnLabel(col), rs.getObject(col));
                    }
                    Object id = fields.get("id");
                    items.add(new Item(id != null ? id.toString() : String.valueOf(index), fields));
                    index++;
                }
                return List.copyOf(items);
            }
        } catch (SQLException e) {
            throw new DataSourceException("JDBC load failed: " + e.getMessage(), e);
        }
    }

    @Override
    public String describe() {
        return "jdbc -> " + url;
    }
}
