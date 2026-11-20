package com.yunect.devflow.personal.internal;

import com.yunect.devflow.personal.api.PersonalWorkOrderPort.WorkKey;
import com.yunect.devflow.personal.api.PersonalWorkOrderConflictException;
import com.yunect.devflow.security.api.SubjectRef;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class PersonalWorkOrderServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("work_order").withUsername("personal").withPassword("test_password");
 @Test void savesPersonalOrderWithVersionConflictAndSafeReplay(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new PersonalWorkOrderService(ds);var alice=new SubjectRef("issuer","alice",true);var other=new SubjectRef("other","alice",true);var one=new WorkKey("t","p",UUID.randomUUID());var two=new WorkKey("t","q",UUID.randomUUID());var request=UUID.randomUUID();var order=List.of(two,one);
  assertEquals(0,service.get(alice).revision());assertEquals(1,service.save(alice,0,request,order));assertEquals(order,service.get(alice).items());assertEquals(0,service.get(other).revision());assertThrows(PersonalWorkOrderConflictException.class,()->service.save(other,0,request,order));assertEquals(2,service.save(alice,1,UUID.randomUUID(),List.of(one,two)));assertEquals(1,service.save(alice,0,request,order));assertEquals(List.of(one,two),service.get(alice).items());assertThrows(PersonalWorkOrderConflictException.class,()->service.save(alice,0,UUID.randomUUID(),order));assertThrows(PersonalWorkOrderConflictException.class,()->service.save(alice,0,request,List.of(one,two)));assertThrows(IllegalArgumentException.class,()->service.save(alice,2,UUID.randomUUID(),List.of(one,one)));assertThrows(SecurityException.class,()->service.get(new SubjectRef("issuer","alice",false)));
 }
 @Test void sameRequestConcurrentRetryIsAppliedOnce() throws Exception {
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());PersonalSchemaMigrator.migrate(ds);var service=new PersonalWorkOrderService(ds);var user=new SubjectRef("issuer","parallel-order",true);var request=UUID.randomUUID();var order=List.of(new WorkKey("t","p",UUID.randomUUID()));var gate=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);try{Callable<Long> action=()->{gate.await();return service.save(user,0,request,order);};var a=pool.submit(action);var b=pool.submit(action);gate.countDown();assertEquals(1,a.get(10,TimeUnit.SECONDS));assertEquals(1,b.get(10,TimeUnit.SECONDS));assertEquals(1,service.get(user).revision());}finally{pool.shutdownNow();}
 }
}
