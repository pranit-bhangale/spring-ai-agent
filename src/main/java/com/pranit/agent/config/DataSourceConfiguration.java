package com.pranit.agent.config;

import com.pranit.agent.loader.ContentLoader;
import com.pranit.agent.parser.CsvRecordParser;
import com.pranit.agent.parser.JsonRecordParser;
import com.pranit.agent.parser.RecordParser;
import com.pranit.agent.source.ContentDataSource;
import com.pranit.agent.source.DataSourceProvider;
import com.pranit.agent.source.JdbcDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class DataSourceConfiguration {

    @Bean
    JsonRecordParser jsonRecordParser(JsonMapper mapper) {
        return new JsonRecordParser(mapper);
    }

    @Bean
    CsvRecordParser csvRecordParser() {
        return new CsvRecordParser();
    }

    @Bean
    DataSourceProvider fileProvider(ContentLoader loader, JsonRecordParser json) {
        return new DataSourceProvider("file", loc -> new ContentDataSource("file", loc, loader, json));
    }

    @Bean
    DataSourceProvider csvProvider(ContentLoader loader, CsvRecordParser csv) {
        return new DataSourceProvider("csv", loc -> new ContentDataSource("csv", loc, loader, csv));
    }

    @Bean
    DataSourceProvider httpProvider(ContentLoader loader, JsonRecordParser json) {
        return new DataSourceProvider("http", loc -> new ContentDataSource("rest", loc, loader, json));
    }

    @Bean
    DataSourceProvider inlineProvider(JsonRecordParser json, CsvRecordParser csv) {
        return new DataSourceProvider("inline", content -> {
            RecordParser parser = content.stripLeading().startsWith("[") || content.stripLeading().startsWith("{")
                    ? json : csv;
            return new ContentDataSource("inline", content, location -> location, parser);
        });
    }

    @Bean
    DataSourceProvider jdbcProvider(PipelineProperties props) {
        return new DataSourceProvider("jdbc", loc -> JdbcDataSource.fromLocator(loc, props));
    }
}
