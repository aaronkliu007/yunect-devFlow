package com.yunect.devflow.requirement.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class RequirementHierarchyServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("hierarchy_test").withUsername("hierarchy").withPassword("test_password");
 @Test void protectsTreeScopeRevisionAndAudit() {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());RequirementSchemaMigrator.migrate(ds);
  var tenant=new TenantId("tree");var project=new ProjectRef(tenant,"p");var other=new ProjectRef(tenant,"other");var manager=new SubjectRef("iss","manager",true);var viewer=new SubjectRef("iss","viewer",true);var actor=new TrustedRequestContext(manager,tenant,"r");var read=new TrustedRequestContext(viewer,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));access.grant(manager,other,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));access.grant(viewer,project,Set.of(ProjectAction.VIEW));
  var requirements=new RequirementService(access,new JdbcRequirementStore(ds));var tree=new RequirementHierarchyService(ds,access,requirements);var a=UUID.randomUUID();var b=UUID.randomUUID();var c=UUID.randomUUID();var foreign=UUID.randomUUID();requirements.create(actor,a,project,"A","");requirements.create(actor,b,project,"B","");requirements.create(actor,c,project,"C","");requirements.create(actor,foreign,other,"foreign","");
  var request=UUID.randomUUID();var relation=tree.change(actor,project,b,1,0,request,a);assertEquals(a,relation.parentId());assertEquals(relation,tree.change(actor,project,b,1,0,request,a));assertEquals(1,tree.children(read,project,a,null,20).items().size());
  tree.change(actor,project,c,1,0,UUID.randomUUID(),b);assertThrows(RequirementConflictException.class,()->tree.change(actor,project,a,1,0,UUID.randomUUID(),c));assertThrows(RuntimeException.class,()->tree.change(actor,project,a,1,0,UUID.randomUUID(),foreign));assertThrows(RequirementConflictException.class,()->tree.change(actor,project,b,1,0,UUID.randomUUID(),a));assertThrows(ProjectAccessDeniedException.class,()->tree.change(read,project,b,1,1,UUID.randomUUID(),null));
  assertNull(tree.change(actor,project,b,1,1,UUID.randomUUID(),null).parentId());assertEquals(2,tree.history(actor,project,b,null,20).items().size());access.revoke(viewer,project);assertThrows(ProjectAccessDeniedException.class,()->tree.get(read,project,b));
 }
 @Test void concurrentOppositeMovesCannotCreateCycle() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());RequirementSchemaMigrator.migrate(ds);var tenant=new TenantId("tree-race");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));var requirements=new RequirementService(access,new JdbcRequirementStore(ds));var tree=new RequirementHierarchyService(ds,access,requirements);var a=UUID.randomUUID();var b=UUID.randomUUID();requirements.create(actor,a,project,"A","");requirements.create(actor,b,project,"B","");var gate=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
  try { java.util.concurrent.Callable<Boolean> first=()->{gate.await();try{tree.change(actor,project,a,1,0,UUID.randomUUID(),b);return true;}catch(RequirementConflictException ex){return false;}};java.util.concurrent.Callable<Boolean> second=()->{gate.await();try{tree.change(actor,project,b,1,0,UUID.randomUUID(),a);return true;}catch(RequirementConflictException ex){return false;}};var x=pool.submit(first);var y=pool.submit(second);gate.countDown();assertNotEquals(x.get(10,java.util.concurrent.TimeUnit.SECONDS),y.get(10,java.util.concurrent.TimeUnit.SECONDS));} finally {pool.shutdownNow();}
 }
 @Test void permitsDeepAcyclicTreesAndStillRejectsCycles() {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());RequirementSchemaMigrator.migrate(ds);var tenant=new TenantId("deep-tree");var project=new ProjectRef(tenant,"p");var user=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(user,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));var requirements=new RequirementService(access,new JdbcRequirementStore(ds));var tree=new RequirementHierarchyService(ds,access,requirements);var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);UUID root=null,previous=null;
  for(int i=0;i<102;i++){var id=UUID.randomUUID();requirements.create(actor,id,project,"需求"+i,"");if(root==null)root=id;if(previous!=null)jdbc.update("INSERT INTO requirement_tree_heads VALUES (?,?,1)",id.toString(),previous.toString());previous=id;}
  var leaf=previous;var originalRoot=root;var newLeaf=UUID.randomUUID();requirements.create(actor,newLeaf,project,"新需求","");assertEquals(leaf,tree.change(actor,project,newLeaf,1,0,UUID.randomUUID(),leaf).parentId());assertThrows(RequirementConflictException.class,()->tree.change(actor,project,originalRoot,1,0,UUID.randomUUID(),newLeaf));
 }
}
