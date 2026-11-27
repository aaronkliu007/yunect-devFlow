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
@Testcontainers class ProjectRepositoryCatalogTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("repo_catalog").withUsername("test").withPassword("test_password");
 @Test void repositoriesAreScopedAuthorizedAndRetryable(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());CodeReferenceSchemaMigrator.migrate(ds);
  var tenant=new TenantId("catalog");var p=new ProjectRef(tenant,"p");var q=new ProjectRef(tenant,"q");var user=new SubjectRef("iss","alice",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,p,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));access.grant(user,q,Set.of(ProjectAction.VIEW));
  var service=new ProjectRepositoryCatalog(ds,access);var id=UUID.randomUUID();var first=service.add(actor,p,id,"主仓库","https://git.example/group/project");assertEquals(first,service.add(actor,p,id,"主仓库","https://git.example/group/project"));assertEquals(1,service.list(actor,p).items().size());assertTrue(service.list(actor,q).items().isEmpty());assertThrows(ProjectAccessDeniedException.class,()->service.add(actor,q,UUID.randomUUID(),"无权限","https://git.example/a/b"));assertThrows(IllegalArgumentException.class,()->service.add(actor,p,UUID.randomUUID(),"不允许凭据","https://user:pass@git.example/a/b"));var request=UUID.randomUUID();assertNotNull(service.archive(actor,p,id,request).archivedAt());assertEquals(0,service.list(actor,p).items().size());assertNotNull(service.archive(actor,p,id,request).archivedAt());access.revoke(user,p);assertThrows(ProjectAccessDeniedException.class,()->service.list(actor,p));
 }
 @Test void searchesBeforePagingWithinProject(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());CodeReferenceSchemaMigrator.migrate(ds);var tenant=new TenantId("repo-pages");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","alice",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT));var service=new ProjectRepositoryCatalog(ds,access);
  service.add(actor,project,UUID.fromString("00000000-0000-0000-0000-000000000001"),"后端 A","https://git.example/team/a");service.add(actor,project,UUID.fromString("00000000-0000-0000-0000-000000000002"),"前端","https://git.example/team/b");service.add(actor,project,UUID.fromString("00000000-0000-0000-0000-000000000003"),"后端 B","https://git.example/team/c");var first=service.page(actor,project,null,1,"后端");assertEquals("后端 A",first.items().getFirst().name());assertNotNull(first.nextCursor());var second=service.page(actor,project,first.nextCursor(),1,"后端");assertEquals("后端 B",second.items().getFirst().name());assertNull(second.nextCursor());assertTrue(service.page(actor,project,null,10,"%").items().isEmpty());
  var id=first.items().getFirst().id();service.archive(actor,project,id,UUID.randomUUID());assertEquals(1,service.history(actor,project,null,10,"后端").items().size());assertEquals("alice",service.history(actor,project,null,10,"后端").items().getFirst().archiveSubject());assertEquals(1,service.page(actor,project,null,10,"后端").items().size());access.revoke(user,project);assertThrows(ProjectAccessDeniedException.class,()->service.history(actor,project,null,10,""));
 }
}
