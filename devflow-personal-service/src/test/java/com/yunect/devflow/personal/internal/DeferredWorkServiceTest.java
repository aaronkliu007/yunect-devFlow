package com.yunect.devflow.personal.internal;

import com.yunect.devflow.security.api.SubjectRef;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class DeferredWorkServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("deferred_work").withUsername("personal").withPassword("test_password");
 @Test void personalMarksAreIdempotentAndIsolatedByIdentityAndProject(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new DeferredWorkService(ds);var alice=new SubjectRef("iss","alice",true);var other=new SubjectRef("other","alice",true);var id=UUID.randomUUID();var another=UUID.randomUUID();
  var first=UUID.randomUUID();var second=UUID.randomUUID();service.set(alice,"t","p",id,first,true);service.set(alice,"t","p",id,first,true);assertEquals(Set.of(id),service.find(alice,"t","p",List.of(id,another)));assertTrue(service.find(other,"t","p",List.of(id)).isEmpty());assertTrue(service.find(alice,"t","other",List.of(id)).isEmpty());service.set(alice,"t","p",id,second,false);service.set(alice,"t","p",id,first,true);assertTrue(service.find(alice,"t","p",List.of(id)).isEmpty());assertThrows(com.yunect.devflow.personal.api.DeferredWorkConflictException.class,()->service.set(alice,"t","p",id,first,false));assertThrows(com.yunect.devflow.personal.api.DeferredWorkConflictException.class,()->service.set(other,"t","p",id,first,true));assertThrows(SecurityException.class,()->service.set(new SubjectRef("iss","alice",false),"t","p",id,UUID.randomUUID(),true));assertThrows(IllegalArgumentException.class,()->service.find(alice,"t","p",Collections.nCopies(101,id)));
 }
 @Test void concurrentRetriesRecordOneEvent() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new DeferredWorkService(ds);var user=new SubjectRef("iss","concurrent",true);var id=UUID.randomUUID();var request=UUID.randomUUID();var gate=new java.util.concurrent.CountDownLatch(1);var pool=java.util.concurrent.Executors.newFixedThreadPool(2);try{java.util.concurrent.Callable<Void> operation=()->{gate.await();service.set(user,"t","p",id,request,true);return null;};var first=pool.submit(operation);var second=pool.submit(operation);gate.countDown();first.get(10,java.util.concurrent.TimeUnit.SECONDS);second.get(10,java.util.concurrent.TimeUnit.SECONDS);assertEquals(Set.of(id),service.find(user,"t","p",List.of(id)));var jdbc=new org.springframework.jdbc.core.JdbcTemplate(ds);assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM personal_deferred_events WHERE request_id=?",Integer.class,request.toString()));}finally{pool.shutdownNow();}
 }
}
