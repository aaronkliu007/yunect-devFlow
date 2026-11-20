package com.yunect.devflow.personal.internal;

import com.yunect.devflow.personal.api.DeferredWorkPort;
import com.yunect.devflow.personal.api.DeferredWorkConflictException;
import com.yunect.devflow.security.api.SubjectRef;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class DeferredWorkService implements DeferredWorkPort {
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;
 public DeferredWorkService(DataSource ds){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));}
 private static void validate(SubjectRef user,String tenant,String project){if(user==null || !user.active() || user.issuer().length()>255 || user.subject().length()>255 || !user.issuer().equals(user.issuer().strip()) || !user.subject().equals(user.subject().strip()))throw new SecurityException("invalid subject");for(var value:new String[]{tenant,project})if(value==null || value.isBlank() || value.length()>128 || !value.equals(value.strip()))throw new IllegalArgumentException("invalid project key");}
 @Override public Set<UUID> find(SubjectRef user,String tenant,String project,List<UUID> ids){
  validate(user,tenant,project);if(ids==null || ids.size()>100 || ids.stream().anyMatch(Objects::isNull))throw new IllegalArgumentException("invalid work items");if(ids.isEmpty())return Set.of();var args=new ArrayList<Object>(List.of(user.issuer(),user.subject(),tenant,project));for(var id:ids)args.add(id.toString());String marks=String.join(",",Collections.nCopies(ids.size(),"?"));return new HashSet<>(jdbc.query("SELECT d.item_id FROM personal_deferred_work d JOIN personal_deferred_owners o ON o.id=d.owner_id WHERE o.issuer=? AND o.subject_id=? AND d.tenant_id=? AND d.project_id=? AND d.item_id IN ("+marks+")",(rs,n)->UUID.fromString(rs.getString(1)),args.toArray()));
 }
 @Override public void set(SubjectRef user,String tenant,String project,UUID id,UUID requestId,boolean deferred){
  validate(user,tenant,project);Objects.requireNonNull(id,"work item required");Objects.requireNonNull(requestId,"request required");try{tx.executeWithoutResult(status->{
   jdbc.update("INSERT INTO personal_deferred_owners(issuer,subject_id) VALUES (?,?) ON DUPLICATE KEY UPDATE id=id",user.issuer(),user.subject());Long owner=jdbc.queryForObject("SELECT id FROM personal_deferred_owners WHERE issuer=? AND subject_id=? FOR UPDATE",Long.class,user.issuer(),user.subject());
   var prior=jdbc.query("SELECT owner_id,tenant_id,project_id,item_id,deferred FROM personal_deferred_events WHERE request_id=? FOR UPDATE",(rs,n)->{if(!Objects.equals(owner,rs.getLong(1)) || !tenant.equals(rs.getString(2)) || !project.equals(rs.getString(3)) || !id.toString().equals(rs.getString(4)) || deferred!=rs.getBoolean(5))throw new DeferredWorkConflictException();return true;},requestId.toString());if(!prior.isEmpty())return;
   if(deferred)jdbc.update("INSERT INTO personal_deferred_work(owner_id,tenant_id,project_id,item_id,created_at) VALUES (?,?,?,?,UTC_TIMESTAMP(6)) ON DUPLICATE KEY UPDATE item_id=item_id",owner,tenant,project,id.toString());else jdbc.update("DELETE FROM personal_deferred_work WHERE owner_id=? AND tenant_id=? AND project_id=? AND item_id=?",owner,tenant,project,id.toString());jdbc.update("INSERT INTO personal_deferred_events(request_id,owner_id,tenant_id,project_id,item_id,deferred,created_at) VALUES (?,?,?,?,?,?,UTC_TIMESTAMP(6))",requestId.toString(),owner,tenant,project,id.toString(),deferred);
  });}catch(org.springframework.dao.DuplicateKeyException duplicate){throw new DeferredWorkConflictException();}
 }
}
