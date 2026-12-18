package com.pranit.agent.model;

public enum Track {

    SPRING("Spring Boot 4, Framework 7, data, security, and running it in production."),
    JAVA("The language and the JVM: virtual threads, records, pattern matching, performance."),
    AI("Spring AI, agents, retrieval, and building safely with AI coding tools.");

    private final String blurb;

    Track(String blurb) {
        this.blurb = blurb;
    }

    public String blurb() {
        return blurb;
    }

}
