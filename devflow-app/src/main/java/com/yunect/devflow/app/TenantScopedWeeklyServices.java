package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.weekly.api.WeeklySnapshotWindow;
import com.yunect.devflow.weekly.internal.*;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.test.api.TestExecutionMetricsPort;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import java.util.List;
import java.util.Objects;

/** Creates all weekly collaborators against one authorized tenant resource. */
final class TenantScopedWeeklyServices implements WeeklyProjectOperations {
 private record Services(JdbcWeeklyPolicy policy,JdbcWeeklySnapshot snapshots,JdbcWeeklyReport reports,JdbcWeeklyAttempts attempts,JdbcWeeklyActions actions) { }
 private final TenantModuleDataSources sources; private final ProjectAccessPort access; private final ProjectSubjectEligibilityPort eligibility;
 private final WorkItemQueryService items; private final IdempotentWorkItemCommandService commands; private final StandaloneInitialWorkItemCreationService initial;
 private final Clock clock; private final WeeklySnapshotWindow captureWindow,generationWindow; private final boolean metricsEnabled; private final TestExecutionMetricsPort metrics;
 TenantScopedWeeklyServices(TenantModuleDataSources sources,ProjectAccessPort access,ProjectSubjectEligibilityPort eligibility,WorkItemQueryService items,IdempotentWorkItemCommandService commands,StandaloneInitialWorkItemCreationService initial,Clock clock,WeeklySnapshotWindow captureWindow,WeeklySnapshotWindow generationWindow,boolean metricsEnabled,TestExecutionMetricsPort metrics){
  this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.eligibility=Objects.requireNonNull(eligibility);this.items=Objects.requireNonNull(items);this.commands=Objects.requireNonNull(commands);this.initial=initial;this.clock=Objects.requireNonNull(clock);this.captureWindow=Objects.requireNonNull(captureWindow);this.generationWindow=Objects.requireNonNull(generationWindow);this.metricsEnabled=metricsEnabled;this.metrics=metrics;
 }
 private Services forProject(TrustedRequestContext actor,ProjectRef project){
  Objects.requireNonNull(project);var source=sources.require(actor,project.tenantId(),"weekly");access.requireAccess(actor,project,ProjectAction.VIEW);
  var policy=new JdbcWeeklyPolicy(source,access,eligibility);var snapshots=new JdbcWeeklySnapshot(source,access,items,clock,captureWindow,policy,metricsEnabled,metrics);
  var reports=new JdbcWeeklyReport(source,access,snapshots,clock,generationWindow,policy);
  return new Services(policy,snapshots,reports,new JdbcWeeklyAttempts(source,access),new JdbcWeeklyActions(source,access,policy,reports,items,commands,initial));
 }
 public JdbcWeeklyPolicy.Policy policy(TrustedRequestContext a,ProjectRef p){return forProject(a,p).policy().get(a,p);}
 public JdbcWeeklyPolicy.Policy savePolicy(TrustedRequestContext a,ProjectRef p,long expected,boolean required,String issuer,String subject,Boolean testMetrics){return forProject(a,p).policy().save(a,p,expected,required,issuer,subject,testMetrics);}
 JdbcWeeklySnapshot.Snapshot capture(TrustedRequestContext a,ProjectRef p,LocalDate week){return forProject(a,p).snapshots().capture(a,p,week);}
 public JdbcWeeklySnapshot.Snapshot snapshot(TrustedRequestContext a,ProjectRef p,LocalDate week,boolean manager){var s=forProject(a,p).snapshots();return manager?s.get(a,p,week):s.getForOwner(a,p,week);}
 public JdbcWeeklyReport.Report report(TrustedRequestContext a,ProjectRef p,LocalDate week,boolean manager){var r=forProject(a,p).reports();return manager?r.getForManager(a,p,week):r.get(a,p,week);}
 public JdbcWeeklyReport.Progress progress(TrustedRequestContext a,ProjectRef p,LocalDate week,boolean manager){var r=forProject(a,p).reports();return manager?r.progress(a,p,week):r.ownerProgress(a,p,week);}
 public JdbcWeeklyReport.Report generate(TrustedRequestContext a,ProjectRef p,LocalDate week){return forProject(a,p).reports().generate(a,p,week);}
 public JdbcWeeklyReport.Report update(TrustedRequestContext a,ProjectRef p,LocalDate week,long version,String summary,String risks){return forProject(a,p).reports().update(a,p,week,version,summary,risks);}
 public JdbcWeeklyReport.Report submit(TrustedRequestContext a,ProjectRef p,LocalDate week,long version,UUID request){return forProject(a,p).reports().submit(a,p,week,version,request);}
 public JdbcWeeklyReport.HistoryPage history(TrustedRequestContext a,ProjectRef p,LocalDate before,int limit){return forProject(a,p).reports().history(a,p,before,limit);}
 public JdbcWeeklyAttempts.Page attempts(TrustedRequestContext a,ProjectRef p,LocalDate week,JdbcWeeklyAttempts.Cursor cursor,int limit){return forProject(a,p).attempts().page(a,p,week,cursor,limit);}
 public List<JdbcWeeklyActions.Action> actions(TrustedRequestContext a,ProjectRef p,LocalDate week,boolean manager){return forProject(a,p).actions().list(a,p,week,manager);}
 public JdbcWeeklyActions.Change createAction(TrustedRequestContext a,ProjectRef p,LocalDate week,UUID item,String title,UUID request,com.yunect.devflow.security.api.SubjectRef assignee,LocalDate due,boolean withPlan){return forProject(a,p).actions().create(a,p,week,item,title,request,assignee,due,withPlan);}
 public JdbcWeeklyActions.Change changeAction(TrustedRequestContext a,ProjectRef p,LocalDate week,UUID item,long expected,boolean active,UUID request){return forProject(a,p).actions().change(a,p,week,item,expected,active,request);}

}
