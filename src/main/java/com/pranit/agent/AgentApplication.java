package com.pranit.agent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;


@SpringBootApplication
@ConfigurationPropertiesScan
public class AgentApplication {
    static void main(String[] args) {
        SpringApplication.run(AgentApplication.class, args);
    }
}