package com.yunect.devflow.personal.internal;

import com.yunect.devflow.personal.api.PersonalSavedViewsPort.*;
import com.yunect.devflow.personal.api.PersonalSavedViewsConflictException;
import com.yunect.devflow.security.api.SubjectRef;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class PersonalSavedViewsServiceTest {
 @Test void savesAndRestoresFocusViews(){var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new PersonalSavedViewsService(ds);var user=new SubjectRef("issuer","focus-views",true);var filters=new Filters("focus",null,null,"ALL","ALL","all","focus","");var view=new View(UUID.randomUUID(),"我的重点",filters);var request=UUID.randomUUID();assertEquals(1,service.put(user,0,request,view));assertEquals(filters,service.list(user).items().getFirst().filters());assertEquals(1,service.put(user,0,request,view));}
 @Test void storesHierarchyScopeWithoutChangingLegacyViewsOrIdempotency(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new PersonalSavedViewsService(ds);var user=new SubjectRef("issuer","hierarchy-views",true);var legacy=new View(UUID.randomUUID(),"单项目",new Filters("all","t","p","ALL","ALL","all","original",""));var legacyRequest=UUID.randomUUID();assertEquals(1,service.put(user,0,legacyRequest,legacy));assertNull(service.list(user).items().getFirst().filters().descendants());
  var scope=new View(UUID.randomUUID(),"含子项目",new Filters("all","t","p","ALL","ALL","all","original","",null,null,null,true));var request=UUID.randomUUID();assertEquals(2,service.put(user,1,request,scope));assertEquals(Boolean.TRUE,service.list(user).items().stream().filter(v->v.id().equals(scope.id())).findFirst().orElseThrow().filters().descendants());assertEquals(2,service.put(user,1,request,scope));assertThrows(PersonalSavedViewsConflictException.class,()->service.put(user,1,request,new View(scope.id(),scope.name(),new Filters("all","t","p","ALL","ALL","all","original","",null,null,null,false))));assertEquals(1,service.put(user,0,legacyRequest,legacy));assertThrows(IllegalArgumentException.class,()->service.put(user,2,UUID.randomUUID(),new View(UUID.randomUUID(),"无项目",new Filters("all",null,null,"ALL","ALL","all","original","",null,null,null,true))));
 }
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("saved_views").withUsername("personal").withPassword("test_password");
 @Test void savesDependencyFilterAndProtectsIdempotentReplay(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new PersonalSavedViewsService(ds);var user=new SubjectRef("issuer","dependency-views",true);var id=UUID.randomUUID();var request=UUID.randomUUID();
  var filters=new Filters("unfinished",null,null,"ALL","ALL","all","original","",null,null,"waiting");var view=new View(id,"等待前置",filters);
  assertEquals(1,service.put(user,0,request,view));assertEquals("waiting",service.list(user).items().getFirst().filters().dependency());assertEquals(1,service.put(user,0,request,view));
  assertThrows(PersonalSavedViewsConflictException.class,()->service.put(user,0,request,new View(id,view.name(),new Filters("unfinished",null,null,"ALL","ALL","all","original","",null,null,"ready"))));
  assertThrows(IllegalArgumentException.class,()->service.put(user,1,UUID.randomUUID(),new View(UUID.randomUUID(),"无效",new Filters("all",null,null,"ALL","ALL","all","original","",null,null,"invalid"))));
 }
 @Test void savesUpcomingDeadlineFilter(){var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new PersonalSavedViewsService(ds);var user=new SubjectRef("issuer","upcoming-user",true);var view=new View(UUID.randomUUID(),"近期任务",new Filters("unfinished",null,null,"ALL","ALL","upcoming","original",""));assertEquals(1,service.put(user,0,UUID.randomUUID(),view));assertEquals("upcoming",service.list(user).items().getFirst().filters().deadline());}
 @Test void persistsProjectScopedIterationAndRejectsConflictingReplay(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new PersonalSavedViewsService(ds);var user=new SubjectRef("issuer","iteration-user",true);var iteration=UUID.randomUUID();var view=new View(UUID.randomUUID(),"迭代工作",new Filters("unfinished","t","p","ALL","ALL","all","original","",iteration));var request=UUID.randomUUID();assertEquals(1,service.put(user,0,request,view));assertEquals(iteration,service.list(user).items().getFirst().filters().iterationId());assertEquals(1,service.put(user,0,request,view));assertThrows(PersonalSavedViewsConflictException.class,()->service.put(user,0,request,new View(view.id(),view.name(),new Filters("unfinished","t","p","ALL","ALL","all","original","",UUID.randomUUID()))));assertThrows(IllegalArgumentException.class,()->service.put(user,1,UUID.randomUUID(),new View(UUID.randomUUID(),"无项目",new Filters("all",null,null,"ALL","ALL","all","original","",iteration))));
 }
 @Test void savesDeletesAndSafelyReplaysWithoutCrossUserAccess(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new PersonalSavedViewsService(ds);var alice=new SubjectRef("issuer","alice",true);var bob=new SubjectRef("issuer","bob",true);var id=UUID.randomUUID();var request=UUID.randomUUID();var filters=new Filters("unfinished","t","p","TASK","HIGH","today","due","登录");var view=new View(id,"今天的任务",filters);
  assertEquals(0,service.list(alice).revision());assertEquals(1,service.put(alice,0,request,view));assertEquals(List.of(view),service.list(alice).items());assertTrue(service.list(bob).items().isEmpty());assertThrows(PersonalSavedViewsConflictException.class,()->service.put(bob,0,request,view));
  assertEquals(2,service.delete(alice,1,UUID.randomUUID(),id));assertTrue(service.list(alice).items().isEmpty());assertEquals(1,service.put(alice,0,request,view));assertTrue(service.list(alice).items().isEmpty());assertThrows(PersonalSavedViewsConflictException.class,()->service.put(alice,0,UUID.randomUUID(),view));assertThrows(PersonalSavedViewsConflictException.class,()->service.put(alice,0,request,new View(id,"不同名称",filters)));assertThrows(SecurityException.class,()->service.list(new SubjectRef("issuer","alice",false)));
 }
 @Test void validatesFiltersAndEnforcesLimit(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new PersonalSavedViewsService(ds);var user=new SubjectRef("issuer","limit-user",true);var good=new Filters("all",null,null,"ALL","ALL","all","original","");
  assertThrows(IllegalArgumentException.class,()->service.put(user,0,UUID.randomUUID(),new View(UUID.randomUUID(),"",good)));assertThrows(IllegalArgumentException.class,()->service.put(user,0,UUID.randomUUID(),new View(UUID.randomUUID(),"bad",new Filters("all","t",null,"ALL","ALL","all","original",""))));assertThrows(IllegalArgumentException.class,()->service.put(user,0,UUID.randomUUID(),new View(UUID.randomUUID(),"bad",new Filters("all",null,null,"BAD","ALL","all","original",""))));
  for(int i=0;i<20;i++)assertEquals(i+1,service.put(user,i,UUID.randomUUID(),new View(UUID.randomUUID(),"view "+i,good)));assertThrows(IllegalArgumentException.class,()->service.put(user,20,UUID.randomUUID(),new View(UUID.randomUUID(),"excess",good)));assertEquals(20,service.list(user).items().size());
 }
 @Test void concurrentRetryCommitsOnce() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new PersonalSavedViewsService(ds);var user=new SubjectRef("issuer","parallel-views",true);var request=UUID.randomUUID();var view=new View(UUID.randomUUID(),"常用",new Filters("all",null,null,"ALL","ALL","all","original",""));var gate=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);try{Callable<Long> operation=()->{gate.await();return service.put(user,0,request,view);};var a=pool.submit(operation);var b=pool.submit(operation);gate.countDown();assertEquals(1,a.get(10,TimeUnit.SECONDS));assertEquals(1,b.get(10,TimeUnit.SECONDS));assertEquals(List.of(view),service.list(user).items());}finally{pool.shutdownNow();}
 }

 @Test void savesAcknowledgementFilterAndPreservesLegacyReplay() {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new PersonalSavedViewsService(ds);var user=new SubjectRef("issuer","ack-views",true);var legacyId=UUID.randomUUID();var request=UUID.randomUUID();var legacy=new View(legacyId,"旧视图",new Filters("all",null,null,"ALL","ALL","all","original",""));assertEquals(1,service.put(user,0,request,legacy));
  var explicitAll=new View(legacyId,"旧视图",new Filters("all",null,null,"ALL","ALL","all","original","",null,"all"));assertEquals(1,service.put(user,0,request,explicitAll));
  var pending=new View(UUID.randomUUID(),"待接手",new Filters("unfinished",null,null,"ALL","ALL","all","original","",null,"pending"));var pendingRequest=UUID.randomUUID();assertEquals(2,service.put(user,1,pendingRequest,pending));assertEquals("pending",service.list(user).items().stream().filter(v->v.id().equals(pending.id())).findFirst().orElseThrow().filters().acknowledgement());assertEquals(2,service.put(user,1,pendingRequest,pending));assertThrows(PersonalSavedViewsConflictException.class,()->service.put(user,1,pendingRequest,new View(pending.id(),pending.name(),new Filters("unfinished",null,null,"ALL","ALL","all","original","",null,"accepted"))));assertThrows(IllegalArgumentException.class,()->service.put(user,2,UUID.randomUUID(),new View(UUID.randomUUID(),"无效",new Filters("all",null,null,"ALL","ALL","all","original","",null,"invalid"))));
 }

}
