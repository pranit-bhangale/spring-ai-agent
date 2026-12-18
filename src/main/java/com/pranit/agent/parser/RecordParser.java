package com.pranit.agent.parser;

import com.pranit.agent.model.Item;

import java.util.List;

@FunctionalInterface
public interface RecordParser {
    
    List<Item> parse(String content);
}