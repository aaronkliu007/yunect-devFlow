package com.yunect.devflow.app;
import com.yunect.devflow.capacity.api.*;
import com.yunect.devflow.capacity.internal.*;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.security.api.*;
import java.time.*;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.*;

@Configuration(proxyBeanMethods=false)
@EnableScheduling
@ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'tenant-module' && '${devflow.modules.capacity.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.capacity.snapshot.enabled:false}' == 'true'")
@ConditionalOnProperty(prefix="devflow.capacity.snapshot.scheduler",name="enabled",havingValue="true")
class TenantCapacitySnapshotSchedulerConfiguration {
 private static final org.slf4j.Logger LOG=LoggerFactory.getLogger(TenantCapacitySnapshotSchedulerConfiguration.class);
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final ProjectCapacitySnapshotPort snapshots;private final DailyCaptureWindow window;private final SubjectRef identity;
 TenantCapacitySnapshotSchedulerConfiguration(TenantModuleDataSources sources,ProjectAccessPort access,ProjectCapacitySnapshotPort snapshots,Environment env){this.sources=sources;this.access=access;this.snapshots=snapshots;this.window=new DailyCaptureWindow(ZoneId.of(env.getRequiredProperty("devflow.capacity.snapshot.zone")),LocalTime.parse(env.getRequiredProperty("devflow.capacity.snapshot.start")),Duration.parse(env.getRequiredProperty("devflow.capacity.snapshot.duration")));this.identity=new SubjectRef(env.getRequiredProperty("devflow.capacity.snapshot.scheduler.issuer"),env.getRequiredProperty("devflow.capacity.snapshot.scheduler.subject"),true);}
 @Scheduled(initialDelayString="${devflow.capacity.snapshot.scheduler.initial-delay:PT1M}",fixedDelayString="${devflow.capacity.snapshot.scheduler.interval:PT15M}")
 void capture(){sources.capacitySourcesForMaintenance().forEach((tenant,source)->{try{ProjectAccessPort scoped=(actor,project,action)->{if(!tenant.equals(project.tenantId()))throw new TenantAccessDeniedException("capacity store tenant mismatch");access.requireAccess(actor,project,action);};var result=new CapacitySnapshotRunner(source,new JdbcCapacitySnapshotPolicy(source,scoped),new ProjectCapacitySnapshotPort(){public Snapshot get(TrustedRequestContext a,com.yunect.devflow.project.api.ProjectRef p,LocalDate d){scoped.requireAccess(a,p,com.yunect.devflow.project.api.ProjectAction.VIEW);return snapshots.get(a,p,d);}public Snapshot capture(TrustedRequestContext a,com.yunect.devflow.project.api.ProjectRef p,LocalDate d){scoped.requireAccess(a,p,com.yunect.devflow.project.api.ProjectAction.VIEW);return snapshots.capture(a,p,d);}},window,Clock.systemUTC(),identity).run();if(result.attempted()>0)LOG.info("capacity snapshot attempts={} succeeded={} failed={}",result.attempted(),result.succeeded(),result.failed());}catch(RuntimeException failure){LOG.warn("Capacity snapshot failed for a configured tenant store; will retry on the next run");}});}
}
