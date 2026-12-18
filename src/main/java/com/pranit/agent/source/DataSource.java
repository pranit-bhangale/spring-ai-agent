package com.pranit.agent.source;

import java.util.List;

public interface DataSource<T> {

    List<T> load();

    String describe();
}
