package com.pranit.agent.loader;

@FunctionalInterface
public interface ContentLoader {

    String read(String location);
}