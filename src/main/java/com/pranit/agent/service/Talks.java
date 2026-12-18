package com.pranit.agent.service;

import com.pranit.agent.json.JsonSupport;
import com.pranit.agent.model.Talk;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;

import java.io.IOException;
import java.util.List;

@Component
public class Talks {

    private final List<Talk> talks;

    public Talks(@Value("classpath:data/talks.json") Resource talksJson) throws IOException {
        this.talks = JsonSupport.mapper()
                .readValue(talksJson.getInputStream(), new TypeReference<>() {
                });
    }

    public List<Talk> getAll() {
        return this.talks;
    }

    public Talk get(int index) {
        return this.talks.get(index);
    }
}
