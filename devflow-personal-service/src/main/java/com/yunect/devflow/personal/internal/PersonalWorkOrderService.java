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

public final class PersonalWorkOrderService implements PersonalWorkOrderPort {
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;
 public PersonalWorkOrderService(DataSource ds){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));}
 private static void user(SubjectRef actor){if(actor==null || !actor.active() || actor.issuer().length()>255 || actor.subject().length()>255 || !actor.issuer().equals(actor.issuer().strip()) || !actor.subject().equals(actor.subject().strip()))throw new SecurityException("invalid subject");}
 private static String digest(long expected,UUID request,List<WorkKey> items){
  if(expected<0 || expected==Long.MAX_VALUE || request==null || items==null || items.size()>10000 || new HashSet<>(items).size()!=items.size())throw new IllegalArgumentException("invalid order");
  try{var hash=MessageDigest.getInstance("SHA-256");for(var item:items){if(item==null || item.id()==null)throw new IllegalArgumentException("invalid item");for(var field:new String[]{item.tenant(),item.project(),item.id().toString()}){if(field==null || field.isBlank() || field.length()>128 || !field.equals(field.strip()))throw new IllegalArgumentException("invalid key");byte[] bytes=field.getBytes(StandardCharsets.UTF_8);hash.update(ByteBuffer.allocate(4).putInt(bytes.length).array());hash.update(bytes);}}return HexFormat.of().formatHex(hash.digest());}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
 }
 private Optional<Long> prior(SubjectRef actor,long expected,UUID request,String hash,boolean lock){return jdbc.query("SELECT h.issuer,h.subject_id,e.expected_revision,e.content_hash,e.result_revision FROM personal_order_events e JOIN personal_order_heads h ON h.id=e.owner_id WHERE e.request_id=?"+(lock?" FOR UPDATE":""),(rs,n)->{if(!actor.issuer().equals(rs.getString(1)) || !actor.subject().equals(rs.getString(2)) || expected!=rs.getLong(3) || !hash.equals(rs.getString(4)))throw new PersonalWorkOrderConflictException();return rs.getLong(5);},request.toString()).stream().findFirst();}
 @Override public Optional<Long> replay(SubjectRef actor,long expected,UUID request,List<WorkKey> items){user(actor);return prior(actor,expected,request,digest(expected,request,items),false);}
 @Override public Order get(SubjectRef actor){user(actor);return tx.execute(status->{var heads=jdbc.query("SELECT id,revision FROM personal_order_heads WHERE issuer=? AND subject_id=? FOR UPDATE",(rs,n)->new long[]{rs.getLong(1),rs.getLong(2)},actor.issuer(),actor.subject());if(heads.isEmpty())return new Order(0,List.of());var head=heads.getFirst();var items=jdbc.query("SELECT tenant_id,project_id,item_id FROM personal_order_items WHERE owner_id=? ORDER BY position_no",(rs,n)->new WorkKey(rs.getString(1),rs.getString(2),UUID.fromString(rs.getString(3))),head[0]);return new Order(head[1],items);});}
 @Override public long save(SubjectRef actor,long expected,UUID request,List<WorkKey> items){
  user(actor);String hash=digest(expected,request,items);try{return tx.execute(status->{jdbc.update("INSERT INTO personal_order_heads(issuer,subject_id,revision) VALUES (?,?,0) ON DUPLICATE KEY UPDATE id=id",actor.issuer(),actor.subject());var head=jdbc.queryForObject("SELECT id,revision FROM personal_order_heads WHERE issuer=? AND subject_id=? FOR UPDATE",(rs,n)->new long[]{rs.getLong(1),rs.getLong(2)},actor.issuer(),actor.subject());var previous=prior(actor,expected,request,hash,true);if(previous.isPresent())return previous.get();if(head==null || head[1]!=expected)throw new PersonalWorkOrderConflictException();jdbc.update("DELETE FROM personal_order_items WHERE owner_id=?",head[0]);var batch=new ArrayList<Object[]>(items.size());for(int i=0;i<items.size();i++){var item=items.get(i);batch.add(new Object[]{head[0],item.tenant(),item.project(),item.id().toString(),i});}if(!batch.isEmpty())jdbc.batchUpdate("INSERT INTO personal_order_items(owner_id,tenant_id,project_id,item_id,position_no) VALUES (?,?,?,?,?)",batch);jdbc.update("UPDATE personal_order_heads SET revision=? WHERE id=?",expected+1,head[0]);jdbc.update("INSERT INTO personal_order_events(request_id,owner_id,expected_revision,content_hash,result_revision,created_at) VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",request.toString(),head[0],expected,hash,expected+1);return expected+1;});}catch(DuplicateKeyException conflict){throw new PersonalWorkOrderConflictException();}
 }
}
