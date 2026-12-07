package com.yunect.devflow.release.internal;
import com.yunect.devflow.release.api.ReleaseReviewPort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
public final class JdbcReleaseReviews implements ReleaseReviewPort {
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final ProjectAccessPort access;private final ProjectReleaseVersionReadPort versions;
 public JdbcReleaseReviews(DataSource ds,ProjectAccessPort access,ProjectReleaseVersionReadPort versions){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);this.versions=Objects.requireNonNull(versions);}
 private void authorize(TrustedRequestContext actor,ProjectRef project,boolean write){access.requireAccess(actor,project,ProjectAction.VIEW);if(write)access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);}
 private Review row(java.sql.ResultSet r)throws java.sql.SQLException{return new Review(r.getLong("sequence_id"),UUID.fromString(r.getString("request_id")),UUID.fromString(r.getString("version_id")),r.getLong("version_revision"),r.getString("version_name"),r.getString("outcome"),r.getString("rationale"),r.getString("evidence"),r.getString("actor_issuer"),r.getString("actor_subject"),r.getObject("created_at",LocalDateTime.class).toInstant(ZoneOffset.UTC));}
 private Review existing(UUID id){return jdbc.query("SELECT * FROM release_reviews WHERE request_id=?",(r,n)->row(r),id.toString()).stream().findFirst().orElse(null);}
 private Review verify(Review v,TrustedRequestContext a,ProjectRef p,UUID version,long revision,String outcome,String rationale,String evidence){var rows=jdbc.query("SELECT tenant_id,project_id FROM release_reviews WHERE request_id=?",(r,n)->new String[]{r.getString(1),r.getString(2)},v.requestId().toString());if(rows.size()!=1||!rows.getFirst()[0].equals(p.tenantId().value())||!rows.getFirst()[1].equals(p.localId())||!v.versionId().equals(version)||v.versionRevision()!=revision||!v.outcome().equals(outcome)||!v.rationale().equals(rationale)||!v.evidence().equals(evidence)||!v.actorIssuer().equals(a.subject().issuer())||!v.actorSubject().equals(a.subject().subject()))throw new IllegalStateException("review request conflict");return v;}
 public Review record(TrustedRequestContext actor,ProjectRef project,UUID version,long revision,UUID request,String outcome,String rationale,String evidence){
  authorize(actor,project,true);if(version==null||request==null||revision<1||outcome==null||!Set.of("APPROVED","REJECTED").contains(outcome)||rationale==null||rationale.isBlank()||rationale.length()>4000||evidence==null||evidence.length()>4000)throw new IllegalArgumentException("invalid review");
  return versions.withLockedVersion(actor,project,version,()->recordLocked(actor,project,version,revision,request,outcome,rationale,evidence));
 }
 private Review recordLocked(TrustedRequestContext actor,ProjectRef project,UUID version,long revision,UUID request,String outcome,String rationale,String evidence){
  var current=versions.get(actor,project,version);var old=existing(request);if(old!=null)return verify(old,actor,project,version,revision,outcome,rationale,evidence);if(current.revision()!=revision||!"PLANNED".equals(current.status()))throw new IllegalStateException("version changed");
  try{return tx.execute(t->{authorize(actor,project,true);var latest=versions.get(actor,project,version);var previous=existing(request);if(previous!=null)return verify(previous,actor,project,version,revision,outcome,rationale,evidence);if(latest.revision()!=revision||!"PLANNED".equals(latest.status()))throw new IllegalStateException("version changed");jdbc.update("INSERT INTO release_reviews (request_id,tenant_id,project_id,version_id,version_revision,version_name,outcome,rationale,evidence,actor_issuer,actor_subject,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),project.tenantId().value(),project.localId(),version.toString(),revision,latest.name(),outcome,rationale,evidence,actor.subject().issuer(),actor.subject().subject());return existing(request);});}catch(DuplicateKeyException conflict){var winner=existing(request);if(winner==null)throw conflict;return verify(winner,actor,project,version,revision,outcome,rationale,evidence);}
 }
 public Page list(TrustedRequestContext actor,ProjectRef project,UUID version,Long before,int limit){authorize(actor,project,false);if(version==null||before!=null&&before<1||limit<1||limit>100)throw new IllegalArgumentException("invalid review page");versions.get(actor,project,version);var rows=jdbc.query("SELECT * FROM release_reviews WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND version_id=? AND (? IS NULL OR sequence_id<?) ORDER BY sequence_id DESC LIMIT ?",(r,n)->row(r),project.tenantId().value(),project.localId(),version.toString(),before,before,limit+1);authorize(actor,project,false);var more=rows.size()>limit;var selected=more?rows.subList(0,limit):rows;return new Page(selected,more?selected.getLast().sequence():null);}
}
