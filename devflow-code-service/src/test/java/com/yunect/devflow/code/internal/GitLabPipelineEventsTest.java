package com.yunect.devflow.code.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class GitLabPipelineEventsTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("pipeline_test").withUsername("test").withPassword("test_password");
 @Test void storesAuthenticatedEventsIdempotentlyAndEnforcesProjectAccess(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());CodeReferenceSchemaMigrator.migrate(ds);
  var tenant=new TenantId("pipeline");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var subject=new SubjectRef("issuer","owner",true);var actor=new TrustedRequestContext(subject,tenant,"request");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(subject,other,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));
  var repo=new ProjectRepositoryCatalog(ds,access).add(actor,project,UUID.randomUUID(),"仓库","https://git.example/team/repo");var binding=new GitLabBindingService(ds,access).create(actor,project,repo.id(),42);var service=new GitLabPipelineEvents(ds,access);var sha="a".repeat(40);
  var input=new GitLabPipelineEvents.Input(42,"https://git.example/team/repo",31,sha,"main","success","https://git.example/team/repo/-/pipelines/31");
  var id=service.capture(binding.binding().id(),binding.secret(),"event-1",input);assertEquals(id,service.capture(binding.binding().id(),binding.secret(),"event-1",input));assertEquals(1,service.list(actor,project,repo.id(),sha).items().size());assertTrue(service.list(actor,other,repo.id(),sha).items().isEmpty());assertThrows(SecurityException.class,()->service.capture(binding.binding().id(),"wrong","event-2",input));
  var viewer=new SubjectRef("issuer","viewer",true);var viewerContext=new TrustedRequestContext(viewer,tenant,"viewer-request");access.grant(viewer,project,Set.of(ProjectAction.VIEW));assertThrows(ProjectAccessDeniedException.class,()->service.list(viewerContext,project,repo.id(),sha));
  var changed=new GitLabPipelineEvents.Input(42,input.projectUrl(),31,sha,"main","failed",input.url());assertThrows(CodeReferenceConflictException.class,()->service.capture(binding.binding().id(),binding.secret(),"event-1",changed));service.capture(binding.binding().id(),binding.secret(),"event-2",changed);assertEquals(2,service.list(actor,project,repo.id(),sha).items().size());access.revoke(subject,project);assertThrows(ProjectAccessDeniedException.class,()->service.list(actor,project,repo.id(),sha));
 }
}
