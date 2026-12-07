package com.yunect.devflow.weekly.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** A project has at most one responsible identity; absent policy is not an enabled project. */
public final class JdbcWeeklyPolicy {
 public record Policy(boolean required,String ownerIssuer,String ownerSubject,long version,boolean testMetricsEnabled) {}
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final ProjectAccessPort access;private final ProjectSubjectEligibilityPort eligibility;
 public JdbcWeeklyPolicy(DataSource ds,ProjectAccessPort access,ProjectSubjectEligibilityPort eligibility){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);this.eligibility=Objects.requireNonNull(eligibility);}
 private void authorize(TrustedRequestContext actor,ProjectRef p){access.requireAccess(actor,p,ProjectAction.VIEW);access.requireAccess(actor,p,ProjectAction.MANAGE_PROJECT);}
 private String key(ProjectRef p){try{var tenant=p.tenantId().value();return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((tenant.length()+":"+tenant+p.localId()).getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
 Policy load(ProjectRef p,boolean lock){var rows=jdbc.query("SELECT required,owner_issuer,owner_subject,version,test_metrics_enabled FROM weekly_project_policies WHERE scope_key=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?"+(lock?" FOR UPDATE":""),(r,n)->new Policy(r.getBoolean(1),r.getString(2),r.getString(3),r.getLong(4),r.getBoolean(5)),key(p),p.tenantId().value(),p.localId());return rows.isEmpty()?null:rows.getFirst();}
 public Policy get(TrustedRequestContext actor,ProjectRef p){authorize(actor,p);return load(p,false);}
 record RequiredProject(String scopeKey,ProjectRef project) {}
 List<RequiredProject> requiredPage(String after,int limit){return requiredPage(after,limit,null);}
 List<RequiredProject> requiredPage(String after,int limit,TenantId tenant){if(limit<1 || limit>500)throw new IllegalArgumentException("invalid page size");return jdbc.query("SELECT scope_key,tenant_id,project_id FROM weekly_project_policies WHERE required=1 AND (? IS NULL OR BINARY tenant_id=BINARY ?) AND (? IS NULL OR scope_key>?) ORDER BY scope_key LIMIT ?",(r,n)->new RequiredProject(r.getString(1),new ProjectRef(new TenantId(r.getString(2)),r.getString(3))),tenant==null?null:tenant.value(),tenant==null?null:tenant.value(),after,after,limit);}

 void requireEnabled(ProjectRef p,boolean lock){var policy=load(p,lock);if(policy==null || !policy.required())throw new WeeklyUnavailableException("NOT_REQUIRED");}
 void requireEligibleOwner(ProjectRef p,boolean lock){var policy=load(p,lock);if(policy==null || !policy.required() || policy.ownerIssuer()==null || policy.ownerSubject()==null || !eligibility.canView(new SubjectRef(policy.ownerIssuer(),policy.ownerSubject(),true),p))throw new WeeklyUnavailableException("OWNER_UNAVAILABLE");}
 void authorizeOwner(TrustedRequestContext actor,ProjectRef p,boolean lock){access.requireAccess(actor,p,ProjectAction.VIEW);var policy=load(p,lock);if(policy==null || !policy.required() || !Objects.equals(policy.ownerIssuer(),actor.subject().issuer()) || !Objects.equals(policy.ownerSubject(),actor.subject().subject()) || !eligibility.canView(actor.subject(),p))throw new SecurityException("weekly report responsibility unavailable");}

 private SubjectRef owner(boolean required,String issuer,String subject,ProjectRef project){if(issuer==null && subject==null){if(required)throw new IllegalArgumentException("responsible member required");return null;}if(issuer==null || subject==null || issuer.isBlank() || subject.isBlank() || issuer.length()>255 || subject.length()>255 || !issuer.equals(issuer.strip()) || !subject.equals(subject.strip()))throw new IllegalArgumentException("invalid identity");var owner=new SubjectRef(issuer,subject,true);if(!eligibility.canView(owner,project))throw new IllegalArgumentException("responsible member unavailable");return owner;}
 public Policy save(TrustedRequestContext actor,ProjectRef p,long expected,boolean required,String issuer,String subject){return save(actor,p,expected,required,issuer,subject,null);}
 public Policy save(TrustedRequestContext actor,ProjectRef p,long expected,boolean required,String issuer,String subject,Boolean testMetricsEnabled){authorize(actor,p);if(expected<0)throw new IllegalArgumentException("invalid version");var owner=owner(required,issuer,subject,p);try{return tx.execute(t->{authorize(actor,p);if(owner!=null && !eligibility.canView(owner,p))throw new IllegalArgumentException("responsible member unavailable");var old=load(p,true);if((old==null?0:old.version())!=expected)throw new IllegalStateException("policy changed");boolean enabled=testMetricsEnabled==null ? old!=null && old.testMetricsEnabled() : testMetricsEnabled;long version=expected+1;if(old==null)jdbc.update("INSERT INTO weekly_project_policies VALUES (?,?,?,?,?,?,?,?)",key(p),p.tenantId().value(),p.localId(),required,issuer,subject,version,enabled);else jdbc.update("UPDATE weekly_project_policies SET required=?,owner_issuer=?,owner_subject=?,version=?,test_metrics_enabled=? WHERE scope_key=?",required,issuer,subject,version,enabled,key(p));jdbc.update("INSERT INTO weekly_project_policy_history (scope_key,version,required,owner_issuer,owner_subject,actor_issuer,actor_subject,changed_at,test_metrics_enabled) VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6),?)",key(p),version,required,issuer,subject,actor.subject().issuer(),actor.subject().subject(),enabled);return load(p,false);});}catch(DuplicateKeyException e){throw new IllegalStateException("policy changed",e);}}
}
