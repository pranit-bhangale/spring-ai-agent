package com.pranit.agent;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "agent.cli.enabled=false")
class AgentApplicationTests {

    @Test
    void contextLoads() {
    }

}
