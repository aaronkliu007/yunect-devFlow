package com.yunect.devflow.capacity.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;
@Testcontainers class ProjectCapacityPlanServiceTest {
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("capacity_plans").withUsername("capacity").withPassword("test_password");
 @Test void plansAreVersionedAndLimitedToEligibleMembers(){var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());CapacitySchemaMigrator.migrate(ds);var calls=new java.util.ArrayList<ProjectAction>();ProjectAccessPort access=(ctx,project,action)->calls.add(action);var allow=new java.util.concurrent.atomic.AtomicBoolean(true);ProjectSubjectEligibilityPort eligible=(subject,project)->allow.get();var service=new ProjectCapacityPlanService(ds,access,eligible);var project=new ProjectRef(new TenantId("t"),"p");var actor=new TrustedRequestContext(new SubjectRef("issuer","manager",true),project.tenantId(),"request");var person=new SubjectRef("issuer","member",true);var date=LocalDate.of(2026,11,22);var id=UUID.randomUUID();var first=service.save(actor,project,person,date,id,0,new BigDecimal("4"),"计划");assertEquals(1,first.version());assertEquals(first,service.save(actor,project,person,date,id,0,new BigDecimal("4"),"计划"));assertEquals(1,service.list(actor,project,date).items().size());assertEquals(1,service.history(actor,project,person,date).items().size());assertNull(service.mine(actor,project,date));assertEquals(0,new BigDecimal("4").compareTo(service.mine(new TrustedRequestContext(person,project.tenantId(),"mine"),project,date).plannedHours()));assertThrows(IllegalStateException.class,()->service.save(actor,project,person,date,UUID.randomUUID(),0,BigDecimal.ONE,""));allow.set(false);assertThrows(IllegalArgumentException.class,()->service.save(actor,project,person,date,UUID.randomUUID(),1,BigDecimal.ONE,""));assertTrue(calls.contains(ProjectAction.MANAGE_PROJECT));}
}
