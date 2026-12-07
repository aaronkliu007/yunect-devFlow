package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.weekly.api.WeeklySnapshotWindow;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import com.yunect.devflow.test.api.TestExecutionMetricsPort;
import java.time.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.*;

@Configuration(proxyBeanMethods=false)
@EnableScheduling
@ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'tenant-module' && '${devflow.modules.weekly.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true' && ('${devflow.weekly.capture.scheduler.enabled:false}' == 'true' || '${devflow.weekly.generation.scheduler.enabled:false}' == 'true')")
class TenantWeeklyScheduledConfiguration {
 @Bean TenantWeeklyScheduler tenantWeeklyScheduler(TenantModuleDataSources sources,ProjectAccessPort access,ProjectSubjectEligibilityPort eligibility,WorkItemQueryService items,ObjectProvider<TestExecutionMetricsPort> metrics,Environment env){
  var zone=ZoneId.of(env.getRequiredProperty("devflow.weekly.zone"));var capture=new WeeklySnapshotWindow(zone,LocalTime.parse(env.getRequiredProperty("devflow.weekly.capture.start")),Duration.parse(env.getRequiredProperty("devflow.weekly.capture.duration")));var generation=new WeeklySnapshotWindow(zone,LocalTime.parse(env.getRequiredProperty("devflow.weekly.generation.start")),Duration.parse(env.getRequiredProperty("devflow.weekly.generation.duration")));
  return new TenantWeeklyScheduler(sources,access,eligibility,items,Clock.systemUTC(),capture,generation,env.getProperty("devflow.weekly.metrics.test-executions.enabled",Boolean.class,false),metrics.getIfAvailable());
 }
 private static SubjectRef identity(Environment env,String prefix){var issuer=env.getRequiredProperty(prefix+".issuer");var subject=env.getRequiredProperty(prefix+".subject");if(issuer.isBlank()||subject.isBlank()||!issuer.equals(issuer.strip())||!subject.equals(subject.strip()))throw new IllegalArgumentException("invalid weekly scheduler identity");return new SubjectRef(issuer,subject,true);}
 private static void log(String kind,TenantWeeklyScheduler.Result r){if(r.attempted()>0||r.storesFailed()>0)org.slf4j.LoggerFactory.getLogger(TenantWeeklyScheduledConfiguration.class).info("weekly {} attempted={} succeeded={} failed={} storesFailed={}",kind,r.attempted(),r.succeeded(),r.failed(),r.storesFailed());}
 @Configuration(proxyBeanMethods=false) @ConditionalOnProperty(prefix="devflow.weekly.capture.scheduler",name="enabled",havingValue="true")
 static class Capture {private final TenantWeeklyScheduler runner;private final SubjectRef actor;Capture(TenantWeeklyScheduler runner,Environment env){this.runner=runner;actor=identity(env,"devflow.weekly.capture.scheduler");}@Scheduled(initialDelayString="${devflow.weekly.capture.scheduler.initial-delay:PT1M}",fixedDelayString="${devflow.weekly.capture.scheduler.interval:PT15M}") void capture(){log("capture",runner.run(actor,false));}}
 @Configuration(proxyBeanMethods=false) @ConditionalOnProperty(prefix="devflow.weekly.generation.scheduler",name="enabled",havingValue="true")
 static class Generation {private final TenantWeeklyScheduler runner;private final SubjectRef actor;Generation(TenantWeeklyScheduler runner,Environment env){this.runner=runner;actor=identity(env,"devflow.weekly.generation.scheduler");}@Scheduled(initialDelayString="${devflow.weekly.generation.scheduler.initial-delay:PT1M}",fixedDelayString="${devflow.weekly.generation.scheduler.interval:PT15M}") void generate(){log("generation",runner.run(actor,true));}}
}
