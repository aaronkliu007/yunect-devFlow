package com.yunect.devflow.ai.internal;

import com.yunect.devflow.ai.api.AiRun;
import java.util.Optional;
import java.util.UUID;

public interface AiRunStore {
    void insert(AiRun run);
    Optional<AiRun> find(UUID id);
    Optional<String> findResult(UUID id);
    boolean start(UUID id);
    boolean complete(UUID id, String result);
    boolean fail(UUID id);
}
