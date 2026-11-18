package com.yunect.devflow.ai.internal;

import com.yunect.devflow.ai.api.AiRun;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class InMemoryAiRunStore implements AiRunStore {
    private final ConcurrentHashMap<UUID, AiRun> runs = new ConcurrentHashMap<>();
    public void insert(AiRun run) {
        if (runs.putIfAbsent(run.id(), run) != null) throw new IllegalStateException("duplicate run");
    }
    public Optional<AiRun> find(UUID id) { return Optional.ofNullable(runs.get(id)); }
    int count() { return runs.size(); }
}
