package com.yunect.devflow.personal.internal;

import com.yunect.devflow.security.api.SubjectRef;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class RecentProjectsServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("recent_projects").withUsername("personal").withPassword("test_password");
 @Test void storesAtMostFiftyPerSubjectAndMovesRevisitedProjectToFront(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new RecentProjectsService(ds);var alice=new SubjectRef("issuer","alice",true);var other=new SubjectRef("other","alice",true);
  for(int i=0;i<51;i++)service.visit(alice,"tenant","p"+i);assertEquals(50,service.list(alice).size());assertTrue(service.list(other).isEmpty());service.visit(alice,"tenant","p1");assertEquals("p1",service.list(alice).getFirst().project());assertEquals(50,service.list(alice).size());assertThrows(SecurityException.class,()->service.list(new SubjectRef("issuer","alice",false)));assertThrows(IllegalArgumentException.class,()->service.visit(alice,"tenant"," "));
 }
 @Test void concurrentVisitsStayBounded() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new RecentProjectsService(ds);var user=new SubjectRef("issuer","parallel",true);var pool=Executors.newFixedThreadPool(4);try{var tasks=new java.util.ArrayList<Future<?>>();for(int i=0;i<60;i++){var id="p"+i;tasks.add(pool.submit(()->service.visit(user,"t",id)));}for(var task:tasks)task.get(20,TimeUnit.SECONDS);assertEquals(50,service.list(user).size());}finally{pool.shutdownNow();}
 }
 @Test void removalIsScopedToIdentityAndProject(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new RecentProjectsService(ds);var one=new SubjectRef("issuer","removal-a",true);var two=new SubjectRef("issuer","removal-b",true);
  service.visit(one,"t","p");service.visit(one,"t","keep");service.visit(two,"t","p");service.remove(one,"t","p");service.remove(one,"t","p");
  assertEquals(java.util.List.of(new com.yunect.devflow.personal.api.RecentProjectsPort.ProjectKey("t","keep")),service.list(one));assertEquals(1,service.list(two).size());assertThrows(SecurityException.class,()->service.remove(new SubjectRef("issuer","removal-a",false),"t","p"));
 }
}
