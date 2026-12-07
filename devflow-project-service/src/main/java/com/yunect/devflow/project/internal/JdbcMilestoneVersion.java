package com.yunect.devflow.project.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcMilestoneVersion implements MilestoneVersionPort {
 private final JdbcTemplate jdbc; private final TransactionTemplate tx; private final ProjectAccessPort access;
 private final ProjectMilestoneReadPort milestones; private final ProjectReleaseVersionReadPort versions;
 public JdbcMilestoneVersion(DataSource ds,ProjectAccessPort access,ProjectMilestoneReadPort milestones,ProjectReleaseVersionReadPort versions){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);this.milestones=Objects.requireNonNull(milestones);this.versions=Objects.requireNonNull(versions);}
 private void authorize(TrustedRequestContext a,ProjectRef p,boolean write){access.requireAccess(a,p,ProjectAction.VIEW);if(write)access.requireAccess(a,p,ProjectAction.MANAGE_PROJECT);}
 private Link read(UUID id){return jdbc.query("SELECT version_id,revision FROM project_milestone_version_links WHERE milestone_id=?",(rs,n)->new Link(id,rs.getString(1)==null?null:UUID.fromString(rs.getString(1)),rs.getLong(2)),id.toString()).stream().findFirst().orElse(new Link(id,null,0));}
 @Override public Link get(TrustedRequestContext a,ProjectRef p,UUID id){authorize(a,p,false);milestones.get(a,p,id);var result=read(id);authorize(a,p,false);return result;}
 @Override public Link change(TrustedRequestContext a,ProjectRef p,UUID id,long expected,UUID request,UUID version){
  authorize(a,p,true);if(id==null||request==null||expected<0||expected==Long.MAX_VALUE)throw new IllegalArgumentException("invalid link");
  return milestones.withLockedMilestone(a,p,id,()->tx.execute(s->{authorize(a,p,true);var events=jdbc.query("SELECT milestone_id,version_id,revision,actor_issuer,actor_subject FROM project_milestone_version_events WHERE request_id=?",(rs,n)->{String v=rs.getString(2);if(!id.toString().equals(rs.getString(1))||!Objects.equals(version==null?null:version.toString(),v)||rs.getLong(3)!=expected+1||!a.subject().issuer().equals(rs.getString(4))||!a.subject().subject().equals(rs.getString(5)))throw new ProjectIterationConflictException();return new Link(id,version,rs.getLong(3));},request.toString());if(!events.isEmpty())return events.getFirst();if(read(id).revision()!=expected)throw new ProjectIterationConflictException();
   java.util.function.Supplier<Link> apply=()->{if(version!=null&&"ARCHIVED".equals(versions.get(a,p,version).status()))throw new ProjectIterationConflictException();jdbc.update("INSERT INTO project_milestone_version_links(milestone_id,version_id,revision) VALUES (?,?,?) ON DUPLICATE KEY UPDATE version_id=VALUES(version_id),revision=VALUES(revision)",id.toString(),version==null?null:version.toString(),expected+1);jdbc.update("INSERT INTO project_milestone_version_events VALUES (?,?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),id.toString(),version==null?null:version.toString(),expected+1,a.subject().issuer(),a.subject().subject());return new Link(id,version,expected+1);};return version==null?apply.get():versions.withLockedVersion(a,p,version,apply);
  }));
 }
 @Override public List<Event> history(TrustedRequestContext a,ProjectRef p,UUID id){authorize(a,p,false);milestones.get(a,p,id);var rows=jdbc.query("SELECT request_id,version_id,revision,actor_issuer,actor_subject,created_at FROM project_milestone_version_events WHERE milestone_id=? ORDER BY revision DESC LIMIT 100",(rs,n)->new Event(UUID.fromString(rs.getString(1)),rs.getString(2)==null?null:UUID.fromString(rs.getString(2)),rs.getLong(3),rs.getString(4),rs.getString(5),rs.getTimestamp(6).toLocalDateTime()),id.toString());authorize(a,p,false);return rows;}
 @Override public List<Summary> summaries(TrustedRequestContext a,ProjectRef p,List<UUID> ids){
  authorize(a,p,false);if(ids==null||ids.size()>100||ids.stream().anyMatch(Objects::isNull)||new HashSet<>(ids).size()!=ids.size())throw new IllegalArgumentException("invalid milestones");if(ids.isEmpty())return List.of();
  var args=new ArrayList<Object>();args.add(p.tenantId().value());args.add(p.localId());ids.forEach(id->args.add(id.toString()));var slots=String.join(",",Collections.nCopies(ids.size(),"?"));
  var rows=jdbc.query("SELECT m.id,l.version_id,v.name FROM project_milestones m LEFT JOIN project_milestone_version_links l ON l.milestone_id=m.id LEFT JOIN project_delivery_versions v ON v.id=l.version_id AND BINARY v.tenant_id=BINARY m.tenant_id AND BINARY v.project_id=BINARY m.project_id WHERE BINARY m.tenant_id=BINARY ? AND BINARY m.project_id=BINARY ? AND m.id IN ("+slots+")",(rs,n)->new Summary(UUID.fromString(rs.getString(1)),rs.getString(2)==null?null:UUID.fromString(rs.getString(2)),rs.getString(3)),args.toArray());if(rows.size()!=ids.size())throw new IllegalArgumentException("milestone unavailable");authorize(a,p,false);return List.copyOf(rows);
 }
}
