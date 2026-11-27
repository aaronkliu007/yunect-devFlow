package com.yunect.devflow.project.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcProjectHierarchyTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("hierarchy_test").withUsername("test").withPassword("test_password");
 @Test void checksDescendantScopeAcrossHiddenIntermediateProjectsWithoutGrantingAccess(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);var tenant=new TenantId("descendant-scope");var alice=new SubjectRef("issuer","alice",true);var bob=new SubjectRef("issuer","bob",true);var a=new TrustedRequestContext(alice,tenant,"a");var b=new TrustedRequestContext(bob,tenant,"b");
  TenantRegistryPort registry=id->Optional.of(new TenantRecord(id,"中心",TenantStatus.ACTIVE,Instant.EPOCH,Instant.EPOCH));TenantMembershipPort members=(who,id)->true;TenantAdministrationPort admins=(who,id)->{};var access=new JdbcProjectAccessService(ds,new TenantBoundaryGuard(),registry,members);var directory=new JdbcProjectDirectory(ds,access,registry,members,admins,new TenantBoundaryGuard(),access);var hierarchy=new JdbcProjectHierarchy(ds,access);
  var root=new ProjectRef(tenant,"root");var hidden=new ProjectRef(tenant,"hidden");var leaf=new ProjectRef(tenant,"leaf");var outside=new ProjectRef(tenant,"outside");for(var p:List.of(root,hidden,leaf,outside))directory.create(a,p,p.localId());hierarchy.setParent(a,hidden,root,0,UUID.randomUUID());hierarchy.setParent(a,leaf,hidden,0,UUID.randomUUID());for(var p:List.of(root,leaf,outside))directory.replacePermissions(a,p,bob,Set.of(ProjectAction.VIEW),0);
  assertTrue(hierarchy.within(b,root,root));assertTrue(hierarchy.within(b,root,leaf));assertFalse(hierarchy.within(b,root,outside));assertThrows(ProjectAccessDeniedException.class,()->hierarchy.within(b,root,hidden));assertThrows(IllegalArgumentException.class,()->hierarchy.within(b,root,new ProjectRef(new TenantId("other"),"leaf")));
  hierarchy.setParent(a,leaf,outside,1,UUID.randomUUID());assertFalse(hierarchy.within(b,root,leaf));
 }
 @Test void hierarchyIsScopedAuthorizedVersionedAndCycleFree(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);
  var tenant=new TenantId("center");var alice=new SubjectRef("issuer","alice",true);var bob=new SubjectRef("issuer","bob",true);var a=new TrustedRequestContext(alice,tenant,"a");var b=new TrustedRequestContext(bob,tenant,"b");
  TenantRegistryPort registry=id->Optional.of(new TenantRecord(id,"中心",TenantStatus.ACTIVE,Instant.EPOCH,Instant.EPOCH));TenantMembershipPort members=(who,id)->true;TenantAdministrationPort admins=(who,id)->{};
  var access=new JdbcProjectAccessService(ds,new TenantBoundaryGuard(),registry,members);var directory=new JdbcProjectDirectory(ds,access,registry,members,admins,new TenantBoundaryGuard(),access);var hierarchy=new JdbcProjectHierarchy(ds,access);
  var p=new ProjectRef(tenant,"parent");var c=new ProjectRef(tenant,"child");var leaf=new ProjectRef(tenant,"leaf");for(var project:List.of(p,c,leaf))directory.create(a,project,project.localId());
  var first=UUID.randomUUID();assertEquals(1,hierarchy.setParent(a,c,p,0,first).revision());assertEquals(p,hierarchy.parent(a,c).parent());assertEquals(1,hierarchy.setParent(a,c,p,0,first).revision());
  assertThrows(ProjectHierarchyConflictException.class,()->hierarchy.setParent(a,c,null,0,UUID.randomUUID()));
  assertThrows(ProjectHierarchyConflictException.class,()->hierarchy.setParent(a,c,leaf,0,first));
  hierarchy.setParent(a,leaf,c,0,UUID.randomUUID());assertThrows(IllegalArgumentException.class,()->hierarchy.setParent(a,p,leaf,0,UUID.randomUUID()));assertThrows(IllegalArgumentException.class,()->hierarchy.setParent(a,c,c,1,UUID.randomUUID()));
  assertThrows(IllegalArgumentException.class,()->hierarchy.setParent(a,c,new ProjectRef(new TenantId("elsewhere"),"parent"),1,UUID.randomUUID()));
  directory.replacePermissions(a,c,bob,Set.of(ProjectAction.VIEW,ProjectAction.MANAGE_PROJECT),0);assertNull(hierarchy.parent(b,c).parent());assertThrows(ProjectAccessDeniedException.class,()->hierarchy.setParent(b,c,null,1,UUID.randomUUID()));
  assertThrows(ProjectAccessDeniedException.class,()->hierarchy.parent(b,p));assertEquals(2,hierarchy.setParent(a,c,null,1,UUID.randomUUID()).revision());assertNull(hierarchy.parent(a,c).parent());
  var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);assertEquals(3L,jdbc.queryForObject("SELECT COUNT(*) FROM project_hierarchy_changes WHERE tenant_id=?",Long.class,tenant.value()));
 }
 @Test void concurrentOppositeMovesCannotCreateACycle() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);
  var tenant=new TenantId("race");var actor=new TrustedRequestContext(new SubjectRef("issuer","alice",true),tenant,"race");
  TenantRegistryPort registry=id->Optional.of(new TenantRecord(id,"中心",TenantStatus.ACTIVE,Instant.EPOCH,Instant.EPOCH));TenantMembershipPort members=(who,id)->true;TenantAdministrationPort admins=(who,id)->{};
  var access=new JdbcProjectAccessService(ds,new TenantBoundaryGuard(),registry,members);var directory=new JdbcProjectDirectory(ds,access,registry,members,admins,new TenantBoundaryGuard(),access);var hierarchy=new JdbcProjectHierarchy(ds,access);
  var a=new ProjectRef(tenant,"a");var b=new ProjectRef(tenant,"b");directory.create(actor,a,"A");directory.create(actor,b,"B");var gate=new java.util.concurrent.CountDownLatch(1);
  try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
   java.util.concurrent.Callable<Boolean> first=()->{gate.await();try{hierarchy.setParent(actor,a,b,0,UUID.randomUUID());return true;}catch(IllegalArgumentException expected){return false;}};
   java.util.concurrent.Callable<Boolean> second=()->{gate.await();try{hierarchy.setParent(actor,b,a,0,UUID.randomUUID());return true;}catch(IllegalArgumentException expected){return false;}};
   var one=pool.submit(first);var two=pool.submit(second);gate.countDown();assertNotEquals(one.get(),two.get());
  }
  assertFalse(b.equals(hierarchy.parent(actor,a).parent()) && a.equals(hierarchy.parent(actor,b).parent()));
 }
 @Test void pagesOnlyVisibleChildrenAndNeverUsesHiddenProjectAsCursor(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);
  var tenant=new TenantId("child-pages");var alice=new SubjectRef("issuer","alice",true);var bob=new SubjectRef("issuer","bob",true);var guest=new SubjectRef("guest-issuer","guest",true);var a=new TrustedRequestContext(alice,tenant,"a");var b=new TrustedRequestContext(bob,tenant,"b");var g=new TrustedRequestContext(guest,tenant,"g");
  TenantRegistryPort registry=id->Optional.of(new TenantRecord(id,"中心",TenantStatus.ACTIVE,Instant.EPOCH,Instant.EPOCH));TenantMembershipPort members=(who,id)->true;TenantAdministrationPort admins=(who,id)->{};
  var access=new JdbcProjectAccessService(ds,new TenantBoundaryGuard(),registry,members,new JdbcProjectGuestEligibility(ds,registry,members));var directory=new JdbcProjectDirectory(ds,access,registry,members,admins,new TenantBoundaryGuard(),access);var hierarchy=new JdbcProjectHierarchy(ds,access);
  var parent=new ProjectRef(tenant,"parent");var first=new ProjectRef(tenant,"a-visible");var hidden=new ProjectRef(tenant,"b-hidden");var last=new ProjectRef(tenant,"c-visible");for(var project:List.of(parent,first,hidden,last))directory.create(a,project,project.localId());for(var child:List.of(first,hidden,last))hierarchy.setParent(a,child,parent,0,UUID.randomUUID());
  directory.replacePermissions(a,parent,bob,Set.of(ProjectAction.VIEW),0);directory.replacePermissions(a,first,bob,Set.of(ProjectAction.VIEW),0);directory.replacePermissions(a,last,bob,Set.of(ProjectAction.VIEW),0);
  var page=hierarchy.children(b,parent,null,1);assertEquals(List.of(first),page.items().stream().map(ProjectSummary::project).toList());assertEquals("a-visible",page.nextCursor());assertFalse(page.incomplete());
  var next=hierarchy.children(b,parent,page.nextCursor(),1);assertEquals(List.of(last),next.items().stream().map(ProjectSummary::project).toList());assertNull(next.nextCursor());assertFalse(next.incomplete());
  directory.replacePermissions(a,parent,guest,Set.of(ProjectAction.VIEW),0);var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);jdbc.update("INSERT INTO project_invitations VALUES (?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",tenant.value(),hidden.localId(),UUID.randomUUID().toString(),guest.issuer(),guest.subject(),"guest-home","VIEW",java.sql.Timestamp.from(Instant.now().plusSeconds(3600)),"ACCEPTED",alice.issuer(),alice.subject());
  assertEquals(List.of(hidden),hierarchy.children(g,parent,null,10).items().stream().map(ProjectSummary::project).toList());jdbc.update("UPDATE project_invitations SET status='REVOKED' WHERE tenant_id=? AND project_id=?",tenant.value(),hidden.localId());assertTrue(hierarchy.children(g,parent,null,10).items().isEmpty());
  assertThrows(ProjectAccessDeniedException.class,()->hierarchy.children(b,parent,"b-hidden",1));directory.replacePermissions(a,parent,bob,Set.of(),1);assertThrows(ProjectAccessDeniedException.class,()->hierarchy.children(b,parent,null,1));
 }
 @Test void rejectsAChildMovedDuringTheRead(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);var tenant=new TenantId("moving");var actor=new TrustedRequestContext(new SubjectRef("issuer","alice",true),tenant,"a");
  TenantRegistryPort registry=id->Optional.of(new TenantRecord(id,"中心",TenantStatus.ACTIVE,Instant.EPOCH,Instant.EPOCH));TenantMembershipPort members=(who,id)->true;TenantAdministrationPort admins=(who,id)->{};var access=new JdbcProjectAccessService(ds,new TenantBoundaryGuard(),registry,members);var directory=new JdbcProjectDirectory(ds,access,registry,members,admins,new TenantBoundaryGuard(),access);var normal=new JdbcProjectHierarchy(ds,access);var parent=new ProjectRef(tenant,"parent");var child=new ProjectRef(tenant,"child");directory.create(actor,parent,"上级");directory.create(actor,child,"子项目");normal.setParent(actor,child,parent,0,UUID.randomUUID());
  var calls=new java.util.concurrent.atomic.AtomicInteger();ProjectAccessPort changing=(who,project,action)->{access.requireAccess(who,project,action);if(project.equals(child) && action==ProjectAction.VIEW && calls.incrementAndGet()==2)new org.springframework.jdbc.core.JdbcTemplate(ds).update("UPDATE project_hierarchy SET parent_id=NULL,revision=revision+1 WHERE tenant_id=? AND project_id=?",tenant.value(),child.localId());};
  assertThrows(ProjectHierarchyConflictException.class,()->new JdbcProjectHierarchy(ds,changing).children(actor,parent,null,50));
 }
 @Test void refusesDescendantCheckWhenAncestryChangesDuringTheRead(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);var tenant=new TenantId("scope-moving");var actor=new TrustedRequestContext(new SubjectRef("issuer","alice",true),tenant,"a");
  TenantRegistryPort registry=id->Optional.of(new TenantRecord(id,"中心",TenantStatus.ACTIVE,Instant.EPOCH,Instant.EPOCH));TenantMembershipPort members=(who,id)->true;TenantAdministrationPort admins=(who,id)->{};var access=new JdbcProjectAccessService(ds,new TenantBoundaryGuard(),registry,members);var directory=new JdbcProjectDirectory(ds,access,registry,members,admins,new TenantBoundaryGuard(),access);var normal=new JdbcProjectHierarchy(ds,access);var root=new ProjectRef(tenant,"root");var child=new ProjectRef(tenant,"child");directory.create(actor,root,"根");directory.create(actor,child,"子");normal.setParent(actor,child,root,0,UUID.randomUUID());
  var calls=new java.util.concurrent.atomic.AtomicInteger();ProjectAccessPort changing=(who,project,action)->{access.requireAccess(who,project,action);if(project.equals(child)&&action==ProjectAction.VIEW&&calls.incrementAndGet()==2)new org.springframework.jdbc.core.JdbcTemplate(ds).update("UPDATE project_hierarchy SET parent_id=NULL,revision=revision+1 WHERE tenant_id=? AND project_id=?",tenant.value(),child.localId());};
  assertThrows(ProjectHierarchyConflictException.class,()->new JdbcProjectHierarchy(ds,changing).within(actor,root,child));
 }
}
