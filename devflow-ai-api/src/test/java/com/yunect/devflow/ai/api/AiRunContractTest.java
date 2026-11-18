package com.yunect.devflow.ai.api;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class AiRunContractTest {
    private final ProjectRef project = new ProjectRef(new TenantId("tenant-a"), "project-1");

    @Test void requiresVersionedSources() {
        assertThrows(IllegalArgumentException.class, () -> new SourceReference("requirement", "42", ""));
        assertThrows(IllegalArgumentException.class, () -> new AiRunRequest(project, "requirements-check", List.of()));
    }

    @Test void copiesSourcesToPreserveAuditContext() {
        var sources = new java.util.ArrayList<>(List.of(new SourceReference("requirement", "42", "v1")));
        var request = new AiRunRequest(project, "requirements-check", sources);
        sources.clear();
        assertEquals(1, request.sources().size());
        assertThrows(UnsupportedOperationException.class, () -> request.sources().clear());
    }
}
