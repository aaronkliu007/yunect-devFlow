package com.yunect.devflow.code.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The source must authenticate a pinned GitLab instance; it is not supplied by the caller. */
public final class GitLabBackfillService {
 public record VerifiedCommit(String revision,String message){}
 @FunctionalInterface public interface Source { List<VerifiedCommit> compare(String repository,long gitlabProjectId,String before,String after); }
 public record Recovery(int added,int total,boolean candidateOverflow){}
 private record Event(long gitlabId,String repository,int total,int included,boolean incomplete,String before,String after,boolean overflow){}
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final ProjectAccessPort access;private final Source source;
 public GitLabBackfillService(DataSource ds,ProjectAccessPort access,Source source){this.jdbc=new JdbcTemplate(ds);this.tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);this.source=Objects.requireNonNull(source);}
 private void authorize(TrustedRequestContext actor,ProjectRef project){access.requireAccess(actor,project,ProjectAction.VIEW);access.requireAccess(actor,project,ProjectAction.MANAGE_PROJECT);}
 private Event event(ProjectRef project,UUID repository,UUID id,boolean lock){var rows=jdbc.query("SELECT b.gitlab_project_id,r.url,e.total_commits,e.included_commits,e.incomplete,e.before_revision,e.after_revision,e.candidate_overflow FROM code_gitlab_push_events e JOIN code_gitlab_bindings b ON b.id=e.binding_id JOIN code_project_repositories r ON r.id=b.repository_id AND BINARY r.tenant_id=BINARY b.tenant_id AND BINARY r.project_id=BINARY b.project_id WHERE e.id=? AND BINARY b.tenant_id=BINARY ? AND BINARY b.project_id=BINARY ? AND b.repository_id=? AND b.revoked_at IS NULL AND r.archived_at IS NULL"+(lock?" FOR UPDATE":""),(rs,n)->new Event(rs.getLong(1),rs.getString(2),rs.getInt(3),rs.getInt(4),rs.getBoolean(5),rs.getString(6),rs.getString(7),rs.getBoolean(8)),id.toString(),project.tenantId().value(),project.localId(),repository.toString());if(rows.size()!=1)throw new CodeReferenceConflictException();return rows.getFirst();}
 public Recovery recover(TrustedRequestContext actor,ProjectRef project,UUID repository,UUID id){
  authorize(actor,project);Objects.requireNonNull(repository);Objects.requireNonNull(id);var initial=event(project,repository,id,false);
  if(!initial.incomplete()||initial.total()>1000||initial.before()==null||initial.after()==null||initial.before().matches("0+")||initial.after().matches("0+"))throw new IllegalArgumentException("push range unavailable for recovery");
  var done=jdbc.query("SELECT candidate_overflow FROM code_gitlab_push_recoveries WHERE event_id=?",(r,n)->r.getBoolean(1),id.toString());if(!done.isEmpty()){authorize(actor,project);return new Recovery(0,initial.total(),initial.overflow());}
  var verified=List.copyOf(source.compare(initial.repository(),initial.gitlabId(),initial.before(),initial.after()));if(verified.size()!=initial.total())throw new CodeReferenceConflictException();var hashes=new LinkedHashMap<String,String>();for(var c:verified){if(c==null||c.revision()==null||!c.revision().matches("(?i)([0-9a-f]{40}|[0-9a-f]{64})")||c.message()==null||c.message().length()>4000||hashes.putIfAbsent(c.revision().toLowerCase(Locale.ROOT),c.message())!=null)throw new CodeReferenceConflictException();}
  return tx.execute(status->{authorize(actor,project);var current=event(project,repository,id,true);if(!current.equals(initial))throw new CodeReferenceConflictException();var prior=jdbc.query("SELECT candidate_overflow FROM code_gitlab_push_recoveries WHERE event_id=?",(r,n)->r.getBoolean(1),id.toString());if(!prior.isEmpty())return new Recovery(0,current.total(),current.overflow());
   var existing=jdbc.query("SELECT revision,message FROM code_gitlab_push_commits WHERE event_id=? ORDER BY ordinal",(r,n)->new VerifiedCommit(r.getString(1),r.getString(2)),id.toString());if(existing.size()!=current.included())throw new CodeReferenceConflictException();for(var c:existing)if(!Objects.equals(hashes.get(c.revision()),c.message()))throw new CodeReferenceConflictException();
   int count=Objects.requireNonNull(jdbc.queryForObject("SELECT (SELECT COUNT(*) FROM code_gitlab_link_candidates WHERE event_id=?)+(SELECT COUNT(*) FROM code_gitlab_typed_candidates WHERE event_id=?)",Integer.class,id.toString(),id.toString()));boolean overflow=current.overflow();int ordinal=existing.size(),added=0;var existingIds=new HashSet<String>();existing.forEach(c->existingIds.add(c.revision()));String base=current.repository();if(base.endsWith("/"))base=base.substring(0,base.length()-1);if(base.endsWith(".git"))base=base.substring(0,base.length()-4);
   for(var c:hashes.entrySet()){if(existingIds.contains(c.getKey()))continue;jdbc.update("INSERT INTO code_gitlab_push_commits(event_id,ordinal,revision,commit_url,message) VALUES (?,?,?,?,?)",id.toString(),ordinal++,c.getKey(),base+"/-/commit/"+c.getKey(),c.getValue());added++;var uuids=GitLabReferenceParser.parse(c.getValue());var codes=GitLabReferenceParser.parseCodes(c.getValue());overflow|=uuids.truncated()||codes.truncated();for(var item:uuids.ids()){if(count>=200){overflow=true;break;}jdbc.update("INSERT INTO code_gitlab_link_candidates(event_id,revision,work_item_id,state,created_at) VALUES (?,?,?,'PENDING',UTC_TIMESTAMP(6))",id.toString(),c.getKey(),item.toString());count++;}for(var item:codes.ids()){if(count>=200){overflow=true;break;}jdbc.update("INSERT INTO code_gitlab_typed_candidates(event_id,revision,object_type,object_number,state,created_at) VALUES (?,?,?,?,'PENDING',UTC_TIMESTAMP(6))",id.toString(),c.getKey(),item.type(),item.number());count++;}}
   if(overflow&&!current.overflow())jdbc.update("UPDATE code_gitlab_push_events SET candidate_overflow=TRUE WHERE id=?",id.toString());jdbc.update("INSERT INTO code_gitlab_push_recoveries(event_id,recovered_commits,candidate_overflow,actor_issuer,actor_subject,recovered_at) VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",id.toString(),current.total(),overflow,actor.subject().issuer(),actor.subject().subject());authorize(actor,project);return new Recovery(added,current.total(),overflow);
  });
 }
}
