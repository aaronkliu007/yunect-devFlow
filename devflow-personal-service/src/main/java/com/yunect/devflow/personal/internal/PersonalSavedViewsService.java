package com.yunect.devflow.personal.internal;

import com.yunect.devflow.personal.api.*;
import com.yunect.devflow.security.api.SubjectRef;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class PersonalSavedViewsService implements PersonalSavedViewsPort {
 private final JdbcTemplate jdbc; private final TransactionTemplate tx;
 public PersonalSavedViewsService(DataSource ds){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));}
 private static void actor(SubjectRef user){if(user==null || !user.active() || user.issuer().isBlank() || user.subject().isBlank() || user.issuer().length()>255 || user.subject().length()>255 || !user.issuer().equals(user.issuer().strip()) || !user.subject().equals(user.subject().strip()))throw new SecurityException("invalid subject");}
 private static boolean allowed(String value,String... options){return value!=null && Arrays.asList(options).contains(value);}
 private static void validate(View view){
  if(view==null || view.id()==null || view.name()==null || view.name().isBlank() || view.name().length()>80 || !view.name().equals(view.name().strip()) || view.filters()==null)throw new IllegalArgumentException("invalid view");
  var f=view.filters();if(!allowed(f.status(),"unfinished","later","all","TODO","IN_PROGRESS","BLOCKED","READY_FOR_TEST","DONE") || !allowed(f.type(),"ALL","TASK","DEFECT") || !allowed(f.priority(),"ALL","LOW","NORMAL","HIGH","URGENT","UNKNOWN") || !allowed(f.deadline(),"all","overdue","today","unscheduled") || !allowed(f.sort(),"original","due","priority","focus","manual") || f.keyword()==null || f.keyword().length()>120)throw new IllegalArgumentException("invalid filters");
  if(f.acknowledgement()!=null && !allowed(f.acknowledgement(),"pending","accepted","unknown"))throw new IllegalArgumentException("invalid acknowledgement filter");
  if(f.iterationId()!=null && f.project()==null)throw new IllegalArgumentException("iteration requires project");
  if((f.tenant()==null)!=(f.project()==null))throw new IllegalArgumentException("invalid project");for(String s:new String[]{f.tenant(),f.project()})if(s!=null && (s.isBlank() || s.length()>128 || !s.equals(s.strip())))throw new IllegalArgumentException("invalid project");
 }
 private static String hash(String... parts){try{var md=MessageDigest.getInstance("SHA-256");for(var part:parts){if(part==null){md.update(ByteBuffer.allocate(4).putInt(-1).array());continue;}var b=part.getBytes(StandardCharsets.UTF_8);md.update(ByteBuffer.allocate(4).putInt(b.length).array());md.update(b);}return HexFormat.of().formatHex(md.digest());}catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}}
 private Optional<Long> prior(SubjectRef user,long expected,UUID request,String hash){return jdbc.query("SELECT h.issuer,h.subject_id,e.expected_revision,e.content_hash,e.result_revision FROM personal_view_events e JOIN personal_view_heads h ON h.id=e.owner_id WHERE e.request_id=? FOR UPDATE",(r,n)->{if(!user.issuer().equals(r.getString(1)) || !user.subject().equals(r.getString(2)) || expected!=r.getLong(3) || !hash.equals(r.getString(4)))throw new PersonalSavedViewsConflictException();return r.getLong(5);},request.toString()).stream().findFirst();}
 @Override public Snapshot list(SubjectRef user){actor(user);return tx.execute(s->{var heads=jdbc.query("SELECT id,revision FROM personal_view_heads WHERE issuer=? AND subject_id=? FOR UPDATE",(r,n)->new long[]{r.getLong(1),r.getLong(2)},user.issuer(),user.subject());if(heads.isEmpty())return new Snapshot(0,List.of());var head=heads.getFirst();var views=jdbc.query("SELECT id,name,status_filter,tenant_id,project_id,type_filter,priority_filter,deadline_filter,sort_filter,keyword,iteration_id,acknowledgement_filter FROM personal_views WHERE owner_id=? ORDER BY name,id",(r,n)->new View(UUID.fromString(r.getString(1)),r.getString(2),new Filters(r.getString(3),r.getString(4),r.getString(5),r.getString(6),r.getString(7),r.getString(8),r.getString(9),r.getString(10),r.getString(11)==null?null:UUID.fromString(r.getString(11)),r.getString(12))),head[0]);return new Snapshot(head[1],views);});}
 private long mutate(SubjectRef user,long expected,UUID request,UUID id,View view){
  actor(user);if(expected<0 || expected==Long.MAX_VALUE || request==null || id==null)throw new IllegalArgumentException("invalid request");if(view!=null)validate(view);var f=view==null?null:view.filters();var digest=view==null?hash("delete",id.toString()):f.iterationId()==null?hash("put",id.toString(),view.name(),f.status(),f.tenant(),f.project(),f.type(),f.priority(),f.deadline(),f.sort(),f.keyword()):hash("put",id.toString(),view.name(),f.status(),f.tenant(),f.project(),f.type(),f.priority(),f.deadline(),f.sort(),f.keyword(),f.iterationId().toString());
  if(view!=null && f.acknowledgement()!=null)digest=hash("put-ack-v1",id.toString(),view.name(),f.status(),f.tenant(),f.project(),f.type(),f.priority(),f.deadline(),f.sort(),f.keyword(),f.iterationId()==null?null:f.iterationId().toString(),f.acknowledgement());
  final var requestDigest=digest;
  try{return tx.execute(s->{jdbc.update("INSERT INTO personal_view_heads(issuer,subject_id,revision) VALUES (?,?,0) ON DUPLICATE KEY UPDATE id=id",user.issuer(),user.subject());var h=jdbc.queryForObject("SELECT id,revision FROM personal_view_heads WHERE issuer=? AND subject_id=? FOR UPDATE",(r,n)->new long[]{r.getLong(1),r.getLong(2)},user.issuer(),user.subject());var previous=prior(user,expected,request,requestDigest);if(previous.isPresent())return previous.get();if(h==null || h[1]!=expected)throw new PersonalSavedViewsConflictException();
   if(view==null){if(jdbc.update("DELETE FROM personal_views WHERE owner_id=? AND id=?",h[0],id.toString())!=1)throw new PersonalSavedViewsConflictException();}
   else{var exists=jdbc.queryForObject("SELECT COUNT(*) FROM personal_views WHERE owner_id=? AND id=?",Long.class,h[0],id.toString());var count=jdbc.queryForObject("SELECT COUNT(*) FROM personal_views WHERE owner_id=?",Long.class,h[0]);if(exists==0 && count>=20)throw new IllegalArgumentException("too many views");jdbc.update("INSERT INTO personal_views(owner_id,id,name,status_filter,tenant_id,project_id,type_filter,priority_filter,deadline_filter,sort_filter,keyword,iteration_id,acknowledgement_filter) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE name=VALUES(name),status_filter=VALUES(status_filter),tenant_id=VALUES(tenant_id),project_id=VALUES(project_id),type_filter=VALUES(type_filter),priority_filter=VALUES(priority_filter),deadline_filter=VALUES(deadline_filter),sort_filter=VALUES(sort_filter),keyword=VALUES(keyword),iteration_id=VALUES(iteration_id),acknowledgement_filter=VALUES(acknowledgement_filter)",h[0],id.toString(),view.name(),f.status(),f.tenant(),f.project(),f.type(),f.priority(),f.deadline(),f.sort(),f.keyword(),f.iterationId()==null?null:f.iterationId().toString(),f.acknowledgement());}
   jdbc.update("UPDATE personal_view_heads SET revision=? WHERE id=?",expected+1,h[0]);jdbc.update("INSERT INTO personal_view_events(request_id,owner_id,expected_revision,content_hash,result_revision,created_at) VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),h[0],expected,requestDigest,expected+1);return expected+1;});}catch(DuplicateKeyException conflict){throw new PersonalSavedViewsConflictException();}
 }
 @Override public long put(SubjectRef user,long expected,UUID request,View view){if(view==null)throw new IllegalArgumentException("view required");return mutate(user,expected,request,view.id(),view);}
 @Override public long delete(SubjectRef user,long expected,UUID request,UUID id){return mutate(user,expected,request,id,null);}
}
