package com.yunect.devflow.code.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.MethodOrderer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers @TestMethodOrder(MethodOrderer.OrderAnnotation.class) class GitLabRetryUpgradeTest {
 @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("gitlab_upgrade").withUsername("test").withPassword("test_password");

 @Test @Order(1) void migratesExistingCandidatesAndProcessesThem() {
  var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  Flyway.configure().dataSource(ds).locations("classpath:db/migration/code_reference").table("flyway_code_reference_history").baselineOnMigrate(true).baselineVersion("0").target("22").load().migrate();
  var tenant = new TenantId("upgrade"); var project = new ProjectRef(tenant, "p");
  var manager = new SubjectRef("iss", "manager", true); var bot = new SubjectRef("iss", "bot", true);
  var actor = new TrustedRequestContext(manager, tenant, "test"); var botActor = new TrustedRequestContext(bot, tenant, "test");
  var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
  access.grant(manager, project, Set.of(ProjectAction.VIEW, ProjectAction.MANAGE_PROJECT));
  access.grant(bot, project, Set.of(ProjectAction.VIEW, ProjectAction.UPDATE_WORK_ITEM, ProjectAction.EDIT_REQUIREMENT));
  var repo = new ProjectRepositoryCatalog(ds, access).add(actor, project, UUID.randomUUID(), "repo", "https://git.example/team/app");
  var binding = new GitLabBindingService(ds, access).create(actor, project, repo.id(), 123);
  var item = UUID.randomUUID(); var req = UUID.randomUUID(); var sha = "a".repeat(40);
  var event = new GitLabPushIngestor(ds, access).capture(binding.binding().id(), binding.secret(), "pre-upgrade", 123, "https://git.example/team/app", "refs/heads/main", 1, List.of(new GitLabPushIngestor.Commit(sha, "https://git.example/team/app/-/commit/" + sha, "REQ-1 #" + item)));
  var jdbc = new JdbcTemplate(ds);
  assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM code_gitlab_typed_candidates WHERE event_id=?", Integer.class, event.id().toString()));
  assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM code_gitlab_link_candidates WHERE event_id=?", Integer.class, event.id().toString()));
  CodeReferenceSchemaMigrator.migrate(ds);
  assertEquals(0, jdbc.queryForObject("SELECT missing_attempts FROM code_gitlab_typed_candidates WHERE event_id=?", Integer.class, event.id().toString()));
  assertEquals(0, jdbc.queryForObject("SELECT missing_attempts FROM code_gitlab_link_candidates WHERE event_id=?", Integer.class, event.id().toString()));
  var refs = new CodeReferenceService(ds, access, (a,p,id) -> { if (!item.equals(id)) throw new IllegalArgumentException("not found"); });
  new GitLabAutoLinkRunner(ds, access, refs, bot, (a,p,type,number) -> req).run(10);
  assertEquals(1, refs.page(botActor, project, item, null, 10).items().size());
  assertEquals(1, new BusinessCodeLinkQuery(ds).list(project, "REQ", req, null, 10).items().size());
  assertEquals("LINKED", new GitLabEventQuery(ds, access).typedCandidates(actor, project, repo.id(), event.id()).getFirst().state());
 }

 @Test @Order(2) void manualRetryRestartsMissingReferenceBudget() {
  var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
  CodeReferenceSchemaMigrator.migrate(ds);
  var tenant = new TenantId("retry-budget"); var project = new ProjectRef(tenant, "p");
  var manager = new SubjectRef("iss", "manager", true); var bot = new SubjectRef("iss", "bot", true);
  var actor = new TrustedRequestContext(manager, tenant, "test");
  var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
  access.grant(manager, project, Set.of(ProjectAction.VIEW, ProjectAction.MANAGE_PROJECT));
  access.grant(bot, project, Set.of(ProjectAction.VIEW, ProjectAction.EDIT_REQUIREMENT, ProjectAction.UPDATE_WORK_ITEM));
  var repo = new ProjectRepositoryCatalog(ds, access).add(actor, project, UUID.randomUUID(), "repo", "https://git.example/team/app");
  var binding = new GitLabBindingService(ds, access).create(actor, project, repo.id(), 123);
  var sha = "b".repeat(40); var item = UUID.randomUUID();
  var event = new GitLabPushIngestor(ds, access).capture(binding.binding().id(), binding.secret(), "retry", 123, "https://git.example/team/app", "refs/heads/main", 1, List.of(new GitLabPushIngestor.Commit(sha, "https://git.example/team/app/-/commit/" + sha, "REQ-1 TASK-1")));
  var refs = new CodeReferenceService(ds, access, (a,p,id) -> { throw new IllegalArgumentException("not found"); });
  var runner = new GitLabAutoLinkRunner(ds, access, refs, bot, (a,p,type,number) -> { if (type.equals("REQ")) throw new IllegalArgumentException("not found"); return item; });
  var jdbc = new JdbcTemplate(ds); var query = new GitLabEventQuery(ds, access);
  for (int n = 0; n < 3; n++) {
   jdbc.update("UPDATE code_gitlab_typed_candidates SET retry_after=UTC_TIMESTAMP(6) WHERE event_id=? AND state='RETRY'", event.id().toString());
   jdbc.update("UPDATE code_gitlab_link_candidates SET retry_after=UTC_TIMESTAMP(6) WHERE event_id=? AND state='RETRY'", event.id().toString());
   runner.run(10);
  }
  assertEquals(List.of("UNRESOLVED", "UNRESOLVED"), query.typedCandidates(actor, project, repo.id(), event.id()).stream().map(GitLabEventQuery.TypedCandidate::state).toList());
  query.retryTyped(actor, project, repo.id(), event.id(), sha, "REQ", 1, UUID.randomUUID());
  query.retryTyped(actor, project, repo.id(), event.id(), sha, "TASK", 1, UUID.randomUUID());
  runner.run(10);
  var candidates = query.typedCandidates(actor, project, repo.id(), event.id());
  assertEquals(List.of("RETRY", "RETRY"), candidates.stream().map(GitLabEventQuery.TypedCandidate::state).toList());
  assertEquals(jdbc.queryForObject("SELECT retry_after FROM code_gitlab_typed_candidates WHERE event_id=? AND object_type='REQ'", java.sql.Timestamp.class, event.id().toString()).toLocalDateTime(), candidates.getFirst().retryAfter());
  assertEquals(jdbc.queryForObject("SELECT retry_after FROM code_gitlab_link_candidates WHERE event_id=?", java.sql.Timestamp.class, event.id().toString()).toLocalDateTime(), candidates.getLast().retryAfter());
  assertEquals(1, jdbc.queryForObject("SELECT missing_attempts FROM code_gitlab_typed_candidates WHERE event_id=? AND object_type='REQ'", Integer.class, event.id().toString()));
  assertEquals(1, jdbc.queryForObject("SELECT missing_attempts FROM code_gitlab_link_candidates WHERE event_id=?", Integer.class, event.id().toString()));
 }
}
