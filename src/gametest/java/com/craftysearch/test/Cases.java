package com.craftysearch.test;

import java.util.LinkedHashMap;
import java.util.Map;

/** Named test cases, in the order they were added. Each starts from {@link Game#reset}. */
final class Cases {
    interface Case {
        void run(Game game) throws Exception;
    }

    private final Map<String, Case> cases = new LinkedHashMap<>();

    void add(String name, Case body) {
        if (cases.put(name, body) != null) throw new IllegalArgumentException("Two cases named " + name);
    }

    Map<String, Case> all() {
        return cases;
    }
}
