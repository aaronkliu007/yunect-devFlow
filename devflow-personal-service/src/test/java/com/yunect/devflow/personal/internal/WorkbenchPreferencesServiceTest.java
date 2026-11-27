package com.yunect.devflow.personal.internal;
import com.yunect.devflow.security.api.SubjectRef;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
@Testcontainers class WorkbenchPreferencesServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("personal_test").withUsername("personal_test").withPassword("test_password");
 @Test void savesOwnLayoutWithConflictAndIdentityIsolation(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new WorkbenchPreferencesService(ds);var alice=new SubjectRef("issuer","alice",true);var sameName=new SubjectRef("other","alice",true);assertEquals(0,service.get(alice).revision());var id=UUID.randomUUID();var layout=List.of("requirement-acceptance","work-items");var hidden=Set.of("design-reviews");var saved=service.save(alice,0,id,"product",layout,hidden);assertEquals(saved,service.save(alice,0,id,"product",layout,hidden));assertEquals(0,service.get(sameName).revision());assertThrows(RuntimeException.class,()->service.save(sameName,0,id,"product",layout,hidden));assertThrows(RuntimeException.class,()->service.save(alice,0,UUID.randomUUID(),"product",layout,hidden));assertThrows(IllegalArgumentException.class,()->service.save(alice,1,UUID.randomUUID(),"product",List.of("unknown"),Set.of()));assertThrows(IllegalArgumentException.class,()->service.save(alice,1,UUID.randomUUID(),"product",List.of("work-items","work-items"),Set.of()));assertThrows(SecurityException.class,()->service.get(new SubjectRef("issuer","alice",false)));
 }
 @Test void simultaneousRetriesCreateOneVersion() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new WorkbenchPreferencesService(ds);var user=new SubjectRef("issuer","concurrent",true);var id=UUID.randomUUID();var latch=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
  try{java.util.concurrent.Callable<com.yunect.devflow.personal.api.WorkbenchPreferences> action=()->{latch.await();return service.save(user,0,id,"developer",List.of("work-items"),Set.of());};var a=pool.submit(action);var b=pool.submit(action);latch.countDown();assertEquals(a.get(10,java.util.concurrent.TimeUnit.SECONDS),b.get(10,java.util.concurrent.TimeUnit.SECONDS));assertEquals(1,service.get(user).revision());}finally{pool.shutdownNow();}
 }
 @Test void recentProjectsCanBeReorderedAndHidden(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new WorkbenchPreferencesService(ds);var user=new SubjectRef("issuer","recent-layout",true);var saved=service.save(user,0,UUID.randomUUID(),"default",List.of("work-items","recent-projects"),Set.of("recent-projects"));assertEquals(List.of("work-items","recent-projects"),saved.order());assertTrue(service.get(user).hidden().contains("recent-projects"));
 }
 @Test void searchWidgetCanBeOrderedAndHiddenByItsOwner(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new WorkbenchPreferencesService(ds);var alice=new SubjectRef("issuer","search-layout",true);var bob=new SubjectRef("issuer","search-other",true);var saved=service.save(alice,0,UUID.randomUUID(),"default",List.of("personal-search","work-items"),Set.of("personal-search"));assertEquals(List.of("personal-search","work-items"),saved.order());assertTrue(service.get(alice).hidden().contains("personal-search"));assertFalse(service.get(bob).hidden().contains("personal-search"));
 }
 @Test void personalMetricsIsOptInAndItsPreferenceIsIsolated(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new WorkbenchPreferencesService(ds);var alice=new SubjectRef("issuer","metrics-layout",true);var bob=new SubjectRef("issuer","metrics-other",true);assertFalse(service.get(alice).order().contains("personal-metrics"));var saved=service.save(alice,0,UUID.randomUUID(),"developer",List.of("personal-metrics","work-items"),Set.of());assertEquals("personal-metrics",saved.order().getFirst());assertEquals(saved,service.get(alice));assertFalse(service.get(bob).order().contains("personal-metrics"));
 }
}
