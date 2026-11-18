package com.yunect.devflow.ai.internal;

import com.yunect.devflow.ai.api.AiRun;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.SubjectRef;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AiRunStore {
    void insert(AiRun run);
    Optional<AiRun> find(UUID id);
    List<AiRun> recentMine(ProjectRef project, SubjectRef subject);
    Optional<String> findResult(UUID id);
    boolean start(UUID id);
    boolean complete(UUID id, String result);
    boolean fail(UUID id);
}
