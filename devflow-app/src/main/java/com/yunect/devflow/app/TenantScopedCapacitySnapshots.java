package com.yunect.devflow.app;
import com.yunect.devflow.capacity.api.*;
import com.yunect.devflow.capacity.internal.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.time.api.TimeEntryService;
import java.time.*;
import java.util.*;
import org.springframework.core.env.Environment;

final class TenantScopedCapacitySnapshots implements ProjectCapacitySnapshotPort,ProjectCapacitySnapshotPolicyPort,ProjectCapacitySnapshotAttemptsPort {
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final ProjectCapacityPlanPort plans;private final TimeEntryService time;private final Clock clock;private final DailyCaptureWindow window;
 TenantScopedCapacitySnapshots(TenantModuleDataSources sources,ProjectAccessPort access,ProjectCapacityPlanPort plans,TimeEntryService time,Environment env){this(sources,access,plans,time,Clock.systemUTC(),new DailyCaptureWindow(ZoneId.of(env.getRequiredProperty("devflow.capacity.snapshot.zone")),LocalTime.parse(env.getRequiredProperty("devflow.capacity.snapshot.start")),Duration.parse(env.getRequiredProperty("devflow.capacity.snapshot.duration"))));}
 TenantScopedCapacitySnapshots(TenantModuleDataSources sources,ProjectAccessPort access,ProjectCapacityPlanPort plans,TimeEntryService time,Clock clock,DailyCaptureWindow window){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.plans=Objects.requireNonNull(plans);this.time=Objects.requireNonNull(time);this.clock=Objects.requireNonNull(clock);this.window=Objects.requireNonNull(window);}
 private javax.sql.DataSource source(TrustedRequestContext a,ProjectRef p){Objects.requireNonNull(p);return sources.require(a,p.tenantId(),"capacity");}
 public Snapshot get(TrustedRequestContext a,ProjectRef p,LocalDate date){return new JdbcProjectCapacitySnapshot(source(a,p),access,plans,time,clock,window).get(a,p,date);}
 public Snapshot capture(TrustedRequestContext a,ProjectRef p,LocalDate date){return new JdbcProjectCapacitySnapshot(source(a,p),access,plans,time,clock,window).capture(a,p,date);}
 public Policy get(TrustedRequestContext a,ProjectRef p){return new JdbcCapacitySnapshotPolicy(source(a,p),access).get(a,p);}
 public Policy save(TrustedRequestContext a,ProjectRef p,UUID request,long expected,boolean enabled){return new JdbcCapacitySnapshotPolicy(source(a,p),access).save(a,p,request,expected,enabled);}
 public Page list(TrustedRequestContext a,ProjectRef p,LocalDate date){return new JdbcCapacitySnapshotAttempts(source(a,p),access).list(a,p,date);}
}
