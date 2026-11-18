package com.yunect.devflow.ai.internal;

import com.yunect.devflow.ai.api.AiRun;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.SubjectRef;
import java.util.List;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.yunect.devflow.ai.api.AiRunStatus;
import java.util.HashMap;
import java.util.Map;

public final class InMemoryAiRunStore implements AiRunStore {
    private final ConcurrentHashMap<UUID, AiRun> runs = new ConcurrentHashMap<>();
    private final Map<UUID, String> results = new HashMap<>();
    public void insert(AiRun run) {
        if (runs.putIfAbsent(run.id(), run) != null) throw new IllegalStateException("duplicate run");
    }
    public Optional<AiRun> find(UUID id) { return Optional.ofNullable(runs.get(id)); }
    public List<AiRun> recentMine(ProjectRef project, SubjectRef subject) {
        return runs.values().stream().filter(run -> run.request().project().equals(project)
                && run.requestedBy().issuer().equals(subject.issuer()) && run.requestedBy().subject().equals(subject.subject()))
                .sorted(Comparator.comparing(AiRun::createdAt).thenComparing(AiRun::id).reversed()).limit(50).toList();
    }
    public synchronized Optional<String> findResult(UUID id) { return Optional.ofNullable(results.get(id)); }
    public synchronized boolean start(UUID id) { return transition(id, AiRunStatus.PENDING, AiRunStatus.RUNNING); }
    public synchronized boolean complete(UUID id, String result) {
        if (result == null || result.isBlank()) throw new IllegalArgumentException("result must not be blank");
        if (!transition(id, AiRunStatus.RUNNING, AiRunStatus.SUCCEEDED)) return false;
        results.put(id, result);
        return true;
    }
    public synchronized boolean fail(UUID id) { return transition(id, AiRunStatus.RUNNING, AiRunStatus.FAILED); }
    private boolean transition(UUID id, AiRunStatus from, AiRunStatus to) {
        var run = runs.get(id);
        if (run == null || run.status() != from) return false;
        runs.put(id, new AiRun(run.id(), run.request(), run.requestedBy(), run.createdAt(), to));
        return true;
    }
    int count() { return runs.size(); }
}
