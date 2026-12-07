package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.weekly.internal.*;
import java.time.LocalDate;
import java.util.*;
interface WeeklyProjectOperations {
 JdbcWeeklyPolicy.Policy policy(TrustedRequestContext a,ProjectRef p);
 JdbcWeeklyPolicy.Policy savePolicy(TrustedRequestContext a,ProjectRef p,long expected,boolean required,String issuer,String subject,Boolean metrics);
 JdbcWeeklySnapshot.Snapshot snapshot(TrustedRequestContext a,ProjectRef p,LocalDate week,boolean manager);
 JdbcWeeklyReport.Report report(TrustedRequestContext a,ProjectRef p,LocalDate week,boolean manager);
 JdbcWeeklyReport.Progress progress(TrustedRequestContext a,ProjectRef p,LocalDate week,boolean manager);
 JdbcWeeklyReport.Report generate(TrustedRequestContext a,ProjectRef p,LocalDate week);
 JdbcWeeklyReport.Report update(TrustedRequestContext a,ProjectRef p,LocalDate week,long version,String summary,String risks);
 JdbcWeeklyReport.Report submit(TrustedRequestContext a,ProjectRef p,LocalDate week,long version,UUID request);
 JdbcWeeklyReport.HistoryPage history(TrustedRequestContext a,ProjectRef p,LocalDate before,int limit);
 JdbcWeeklyAttempts.Page attempts(TrustedRequestContext a,ProjectRef p,LocalDate week,JdbcWeeklyAttempts.Cursor cursor,int limit);
 List<JdbcWeeklyActions.Action> actions(TrustedRequestContext a,ProjectRef p,LocalDate week,boolean manager);
 JdbcWeeklyActions.Change createAction(TrustedRequestContext a,ProjectRef p,LocalDate week,UUID item,String title,UUID request,SubjectRef assignee,LocalDate due,boolean withPlan);
 JdbcWeeklyActions.Change changeAction(TrustedRequestContext a,ProjectRef p,LocalDate week,UUID item,long expected,boolean active,UUID request);
}
