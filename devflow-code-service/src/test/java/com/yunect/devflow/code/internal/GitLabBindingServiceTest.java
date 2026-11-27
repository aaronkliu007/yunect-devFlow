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
@Testcontainers class GitLabBindingServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("gitlab_binding").withUsername("test").withPassword("test_password");
 @Test void projectAdminCanIssueAndRevokeAnIsolatedWebhookCredential(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());CodeReferenceSchemaMigrator.migrate(ds);var tenant=new TenantId("gitlab-binding");var project=new ProjectRef(tenant,"p");var subject=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(subject,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(subject,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));var repo=new ProjectRepositoryCatalog(ds,access).add(actor,project,UUID.randomUUID(),"服务端","https://git.example/team/api");var bindings=new GitLabBindingService(ds,access);var issued=bindings.create(actor,project,repo.id(),123L);assertNotNull(issued.secret());assertEquals(123L,bindings.authenticate(issued.binding().id(),issued.secret()).gitlabProjectId());assertThrows(SecurityException.class,()->bindings.authenticate(issued.binding().id(),"wrong"));assertFalse(bindings.list(actor,project).toString().contains(issued.secret()));assertEquals(issued.binding(),bindings.get(actor,project,repo.id()));bindings.revoke(actor,project,issued.binding().id());bindings.revoke(actor,project,issued.binding().id());assertNull(bindings.get(actor,project,repo.id()));assertThrows(SecurityException.class,()->bindings.authenticate(issued.binding().id(),issued.secret()));access.revoke(subject,project);assertThrows(ProjectAccessDeniedException.class,()->bindings.list(actor,project));
 }
}
