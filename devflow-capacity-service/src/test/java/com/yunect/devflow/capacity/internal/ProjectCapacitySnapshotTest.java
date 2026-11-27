package com.yunect.devflow.capacity.internal;
import com.yunect.devflow.capacity.api.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.time.api.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
@Testcontainers class ProjectCapacitySnapshotTest {
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("capacity_snapshots").withUsername("capacity").withPassword("test_password");
 @Test void snapshotIsImmutableAndCannotBeBackfilled(){var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());CapacitySchemaMigrator.migrate(ds);var access=mock(ProjectAccessPort.class);var plans=mock(ProjectCapacityPlanPort.class);var time=mock(TimeEntryService.class);var date=LocalDate.of(2026,11,22);var project=new ProjectRef(new TenantId("t"),"p");var actor=new TrustedRequestContext(new SubjectRef("iss","manager",true),project.tenantId(),"request");var window=new DailyCaptureWindow(ZoneId.of("Asia/Shanghai"),LocalTime.of(2,0),Duration.ofHours(2));var clock=Clock.fixed(Instant.parse("2026-11-22T18:30:00Z"),ZoneOffset.UTC);var service=new JdbcProjectCapacitySnapshot(ds,access,plans,time,clock,window);var plan=new ProjectCapacityPlanPort.Plan("iss","alice",date,1,new BigDecimal("4"),"","iss","manager",LocalDateTime.now());when(plans.list(actor,project,date)).thenReturn(new ProjectCapacityPlanPort.Page(List.of(plan),false));when(time.summary(eq(actor),eq(project),any())).thenReturn(new TimeEntrySummary(1,new BigDecimal("3"),List.of(new TimeEntrySummaryPerson("iss","bob",1,new BigDecimal("3"))),List.of(),List.of()));var first=service.capture(actor,project,date);assertEquals(2,first.members().size());assertEquals(first,service.capture(actor,project,date));verify(time,times(1)).summary(eq(actor),eq(project),any());assertThrows(IllegalStateException.class,()->service.capture(actor,project,date.minusDays(1)));verify(access,atLeastOnce()).requireAccess(actor,project,ProjectAction.VIEW_PROJECT_TIME);}
 @Test void incompletePlanDataCannotBecomeAFormalSnapshot(){var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());CapacitySchemaMigrator.migrate(ds);var access=mock(ProjectAccessPort.class);var plans=mock(ProjectCapacityPlanPort.class);var time=mock(TimeEntryService.class);var date=LocalDate.of(2026,11,22);var project=new ProjectRef(new TenantId("t"),"incomplete");var actor=new TrustedRequestContext(new SubjectRef("iss","manager",true),project.tenantId(),"request");var service=new JdbcProjectCapacitySnapshot(ds,access,plans,time,Clock.fixed(Instant.parse("2026-11-22T18:30:00Z"),ZoneOffset.UTC),new DailyCaptureWindow(ZoneId.of("Asia/Shanghai"),LocalTime.of(2,0),Duration.ofHours(2)));when(plans.list(actor,project,date)).thenReturn(new ProjectCapacityPlanPort.Page(List.of(),true));assertThrows(IllegalStateException.class,()->service.capture(actor,project,date));assertNull(service.get(actor,project,date));verifyNoInteractions(time);}
}
