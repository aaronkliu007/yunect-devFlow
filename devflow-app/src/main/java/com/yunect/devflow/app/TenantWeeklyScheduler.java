package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.weekly.api.WeeklySnapshotWindow;
import com.yunect.devflow.weekly.internal.*;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import com.yunect.devflow.test.api.TestExecutionMetricsPort;
import java.time.Clock;
import java.util.Objects;

/** Processes each configured weekly store independently, scoped to its owning tenant. */
final class TenantWeeklyScheduler {
 private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(TenantWeeklyScheduler.class);
 record Result(int attempted,int succeeded,int failed,int storesFailed){}
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final ProjectSubjectEligibilityPort eligibility;private final WorkItemQueryService items;private final Clock clock;private final WeeklySnapshotWindow capture,generation;private final boolean quality;private final TestExecutionMetricsPort metrics;
 TenantWeeklyScheduler(TenantModuleDataSources sources,ProjectAccessPort access,ProjectSubjectEligibilityPort eligibility,WorkItemQueryService items,Clock clock,WeeklySnapshotWindow capture,WeeklySnapshotWindow generation,boolean quality,TestExecutionMetricsPort metrics){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.eligibility=Objects.requireNonNull(eligibility);this.items=Objects.requireNonNull(items);this.clock=Objects.requireNonNull(clock);this.capture=Objects.requireNonNull(capture);this.generation=Objects.requireNonNull(generation);this.quality=quality;this.metrics=metrics;}
 Result run(SubjectRef identity,boolean generate){int attempted=0,succeeded=0,failed=0,storesFailed=0;
  for(var entry:sources.weeklySourcesForMaintenance().entrySet())try{
   var tenant=entry.getKey();var ds=entry.getValue();ProjectAccessPort scoped=(actor,project,action)->{if(!tenant.equals(project.tenantId())||!tenant.equals(actor.tenantId()))throw new TenantAccessDeniedException("weekly store tenant mismatch");access.requireAccess(actor,project,action);};
   ProjectSubjectEligibilityPort scopedEligibility=(user,project)->tenant.equals(project.tenantId())&&eligibility.canView(user,project);
   var policy=new JdbcWeeklyPolicy(ds,scoped,scopedEligibility);var snapshots=new JdbcWeeklySnapshot(ds,scoped,items,clock,capture,policy,quality,metrics);
   if(generate){var reports=new JdbcWeeklyReport(ds,scoped,snapshots,clock,generation,policy);var result=new WeeklyGenerationRunner(ds,policy,reports,generation,clock,identity,tenant).run();attempted+=result.attempted();succeeded+=result.succeeded();failed+=result.failed();}
   else{var result=new WeeklyCaptureRunner(ds,policy,snapshots,capture,clock,identity,tenant).run();attempted+=result.attempted();succeeded+=result.succeeded();failed+=result.failed();}
  }catch(RuntimeException failure){storesFailed++;LOG.warn("weekly {} store unavailable tenant={}; retry on next run",generate?"generation":"capture",entry.getKey().value());}
  return new Result(attempted,succeeded,failed,storesFailed);
 }
}
