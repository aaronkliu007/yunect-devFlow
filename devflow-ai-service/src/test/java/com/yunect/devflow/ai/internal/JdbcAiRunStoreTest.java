package com.yunect.devflow.ai.internal;

import com.yunect.devflow.ai.api.*;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcAiRunStoreTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("ai_test").withUsername("ai_test").withPassword("test_password");

    @Test void persistsRunAndOrderedSourcesAcrossStoreInstances() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        AiSchemaMigrator.migrate(ds);
        var request = new AiRunRequest(new ProjectRef(new TenantId("tenant-a"), "project-1"), "requirements-check", List.of(new SourceReference("requirement", "需求一", "v1"), new SourceReference("document", "doc-2", "v2")));
        var run = new AiRun(UUID.randomUUID(), request, new SubjectRef("issuer", "user", true), Instant.parse("2026-11-18T00:00:00Z"), AiRunStatus.PENDING);
        new JdbcAiRunStore(ds).insert(run);
        assertEquals(run, new JdbcAiRunStore(ds).find(run.id()).orElseThrow());
        assertEquals(List.of(run), new JdbcAiRunStore(ds).recentMine(request.project(), run.requestedBy()));
        assertTrue(new JdbcAiRunStore(ds).recentMine(request.project(), new SubjectRef("issuer", "user ", true)).isEmpty());
        assertTrue(new JdbcAiRunStore(ds).recentMine(new ProjectRef(new TenantId("tenant-a"), "project-1 "), run.requestedBy()).isEmpty());
        assertThrows(RuntimeException.class, () -> new JdbcAiRunStore(ds).insert(run));
    }

    @Test void storesResultOnlyWithSuccessfulAtomicTransition() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        AiSchemaMigrator.migrate(ds);
        var store = new JdbcAiRunStore(ds);
        var request = new AiRunRequest(new ProjectRef(new TenantId("a"), "p"), "requirements-check", List.of(new SourceReference("requirement", "r", "1")));
        var run = new AiRun(UUID.randomUUID(), request, new SubjectRef("issuer", "alice", true), Instant.now(), AiRunStatus.PENDING);
        store.insert(run);
        assertTrue(store.start(run.id()));
        assertFalse(store.start(run.id()));
        assertTrue(store.complete(run.id(), "草稿结果"));
        assertFalse(store.complete(run.id(), "覆盖结果"));
        assertEquals(AiRunStatus.SUCCEEDED, store.find(run.id()).orElseThrow().status());
        assertEquals("草稿结果", store.findResult(run.id()).orElseThrow());
    }

    @Test void onlyTimedOutRunningWorkCanBeRecoveredAndLateResultCannotOverwriteIt() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        AiSchemaMigrator.migrate(ds);
        var store = new JdbcAiRunStore(ds);
        var request = new AiRunRequest(new ProjectRef(new TenantId("a"), "p"), "requirements-check", List.of(new SourceReference("requirement", "r", "1")));
        var run = new AiRun(UUID.randomUUID(), request, new SubjectRef("issuer", "alice", true), Instant.now(), AiRunStatus.PENDING);
        store.insert(run);
        assertFalse(store.failStale(run.id(), 660));
        assertTrue(store.start(run.id()));
        assertFalse(store.failStale(run.id(), 660));
        new org.springframework.jdbc.core.JdbcTemplate(ds).update("UPDATE ai_runs SET started_at=UTC_TIMESTAMP(6) - INTERVAL 661 SECOND WHERE id=?", run.id().toString());
        assertTrue(store.failStale(run.id(), 660));
        assertFalse(store.complete(run.id(), "late result"));
        assertEquals(AiRunStatus.FAILED, store.find(run.id()).orElseThrow().status());
        assertTrue(store.findResult(run.id()).isEmpty());
    }
}
