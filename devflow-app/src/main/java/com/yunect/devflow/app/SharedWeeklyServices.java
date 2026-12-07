package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.weekly.internal.*;
import java.time.LocalDate;
import java.util.*;
final class SharedWeeklyServices implements WeeklyProjectOperations {
 private final JdbcWeeklyPolicy policy;private final JdbcWeeklySnapshot snapshots;private final JdbcWeeklyReport reports;private final JdbcWeeklyAttempts attempts;private final JdbcWeeklyActions actions;
 SharedWeeklyServices(JdbcWeeklyPolicy p,JdbcWeeklySnapshot s,JdbcWeeklyReport r,JdbcWeeklyAttempts t,JdbcWeeklyActions a){policy=p;snapshots=s;reports=r;attempts=t;actions=a;}
 public JdbcWeeklyPolicy.Policy policy(TrustedRequestContext a,ProjectRef p){return policy.get(a,p);}
 public JdbcWeeklyPolicy.Policy savePolicy(TrustedRequestContext a,ProjectRef p,long e,boolean r,String i,String s,Boolean m){return policy.save(a,p,e,r,i,s,m);}
 public JdbcWeeklySnapshot.Snapshot snapshot(TrustedRequestContext a,ProjectRef p,LocalDate w,boolean m){return m?snapshots.get(a,p,w):snapshots.getForOwner(a,p,w);}
 public JdbcWeeklyReport.Report report(TrustedRequestContext a,ProjectRef p,LocalDate w,boolean m){return m?reports.getForManager(a,p,w):reports.get(a,p,w);}
 public JdbcWeeklyReport.Progress progress(TrustedRequestContext a,ProjectRef p,LocalDate w,boolean m){return m?reports.progress(a,p,w):reports.ownerProgress(a,p,w);}
 public JdbcWeeklyReport.Report generate(TrustedRequestContext a,ProjectRef p,LocalDate w){return reports.generate(a,p,w);}
 public JdbcWeeklyReport.Report update(TrustedRequestContext a,ProjectRef p,LocalDate w,long v,String s,String r){return reports.update(a,p,w,v,s,r);}
 public JdbcWeeklyReport.Report submit(TrustedRequestContext a,ProjectRef p,LocalDate w,long v,UUID id){return reports.submit(a,p,w,v,id);}
 public JdbcWeeklyReport.HistoryPage history(TrustedRequestContext a,ProjectRef p,LocalDate b,int l){return reports.history(a,p,b,l);}
 public JdbcWeeklyAttempts.Page attempts(TrustedRequestContext a,ProjectRef p,LocalDate w,JdbcWeeklyAttempts.Cursor c,int l){return attempts.page(a,p,w,c,l);}
 public List<JdbcWeeklyActions.Action> actions(TrustedRequestContext a,ProjectRef p,LocalDate w,boolean m){return actions.list(a,p,w,m);}
 public JdbcWeeklyActions.Change createAction(TrustedRequestContext a,ProjectRef p,LocalDate w,UUID id,String t,UUID r,SubjectRef s,LocalDate d,boolean plan){return actions.create(a,p,w,id,t,r,s,d,plan);}
 public JdbcWeeklyActions.Change changeAction(TrustedRequestContext a,ProjectRef p,LocalDate w,UUID id,long e,boolean active,UUID request){return actions.change(a,p,w,id,e,active,request);}
}
