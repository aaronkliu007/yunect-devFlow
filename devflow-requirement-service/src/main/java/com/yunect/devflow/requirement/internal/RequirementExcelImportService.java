package com.yunect.devflow.requirement.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.RequirementVersion;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 需求模块独立拥有预览批次，确认与新增需求在同一事务中完成。 */
public final class RequirementExcelImportService {
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final ProjectAccessPort access;
 public record Preview(UUID id,String state,List<RequirementVersion> items) {public Preview {items=List.copyOf(items);}}
 private record Batch(String state,String request,boolean expired) {}
 public RequirementExcelImportService(DataSource ds,ProjectAccessPort access){this.jdbc=new JdbcTemplate(ds);this.tx=new TransactionTemplate(new DataSourceTransactionManager(ds));this.access=Objects.requireNonNull(access);}
 private void authorize(TrustedRequestContext actor,ProjectRef project){access.requireAccess(actor,project,ProjectAction.EDIT_REQUIREMENT);}
 public byte[] template(TrustedRequestContext actor,ProjectRef project){authorize(actor,project);return new RequirementExcelTemplate().template();}
 public UUID createPreview(TrustedRequestContext actor,ProjectRef project,String filename,java.io.InputStream content){authorize(actor,project);var rows=new RequirementExcelTemplate().preview(filename,content);return createPreview(actor,project,rows);}
 public UUID createPreview(TrustedRequestContext actor,ProjectRef project,List<RequirementExcelTemplate.Row> rows){
  authorize(actor,project);if(rows==null || rows.isEmpty() || rows.size()>500)throw new IllegalArgumentException("导入数据不能为空或超过500条");
  var id=UUID.randomUUID();var values=new ArrayList<RequirementVersion>();for(var row:rows){if(row==null)throw new IllegalArgumentException("无效需求行");values.add(new RequirementVersion(UUID.randomUUID(),project,1,row.title,row.description));}
  return tx.execute(s->{jdbc.update("INSERT INTO requirement_excel_batches VALUES (?,?,?,?,?,'PREVIEW',NULL,UTC_TIMESTAMP(6),DATE_ADD(UTC_TIMESTAMP(6),INTERVAL 24 HOUR),NULL)",id.toString(),project.tenantId().value(),project.localId(),actor.subject().issuer(),actor.subject().subject());int index=0;for(var v:values)jdbc.update("INSERT INTO requirement_excel_rows VALUES (?,?,?,?,?)",id.toString(),++index,v.id().toString(),v.title(),v.description());return id;});
 }
 private Batch batch(TrustedRequestContext actor,ProjectRef project,UUID id,boolean lock){
  if(id==null)throw new IllegalArgumentException("无效批次");var found=jdbc.query("SELECT state,confirm_request_id,expires_at<=UTC_TIMESTAMP(6) FROM requirement_excel_batches WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND BINARY actor_issuer=BINARY ? AND BINARY actor_subject=BINARY ?"+(lock?" FOR UPDATE":""),(rs,n)->new Batch(rs.getString(1),rs.getString(2),rs.getBoolean(3)),id.toString(),project.tenantId().value(),project.localId(),actor.subject().issuer(),actor.subject().subject());
  return found.stream().findFirst().orElseThrow(()->new IllegalArgumentException("导入批次不可用"));
 }
 private List<RequirementVersion> rows(ProjectRef project,UUID id){return jdbc.query("SELECT requirement_id,title,description FROM requirement_excel_rows WHERE batch_id=? ORDER BY row_index",(rs,n)->new RequirementVersion(UUID.fromString(rs.getString(1)),project,1,rs.getString(2),rs.getString(3)),id.toString());}
 private static String contentHash(ProjectRef project,List<RequirementVersion> values){try{var hash=java.security.MessageDigest.getInstance("SHA-256");var fields=new ArrayList<String>();fields.add(project.tenantId().value());fields.add(project.localId());for(var v:values){fields.add(v.title());fields.add(v.description());}for(var field:fields){var bytes=field.getBytes(java.nio.charset.StandardCharsets.UTF_8);hash.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());hash.update(bytes);}return java.util.HexFormat.of().formatHex(hash.digest());}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 public Preview getPreview(TrustedRequestContext actor,ProjectRef project,UUID id){authorize(actor,project);return tx.execute(s->{var batch=batch(actor,project,id,true);if(batch.state().equals("EXPIRED") || (batch.expired() && batch.state().equals("PREVIEW")))throw new IllegalArgumentException("预览已过期");return new Preview(id,batch.state(),rows(project,id));});}
 public int cleanupExpiredPreviews(int limit){
  if(limit<1 || limit>100)throw new IllegalArgumentException("清理批次数量无效");
  return tx.execute(s->{var ids=jdbc.queryForList("SELECT id FROM requirement_excel_batches WHERE state='PREVIEW' AND expires_at<=UTC_TIMESTAMP(6) ORDER BY expires_at,id LIMIT ? FOR UPDATE SKIP LOCKED",String.class,limit);for(var id:ids){jdbc.update("UPDATE requirement_excel_batches SET state='EXPIRED' WHERE id=? AND state='PREVIEW'",id);jdbc.update("DELETE FROM requirement_excel_rows WHERE batch_id=?",id);}return ids.size();});
 }
 public void cancelPreview(TrustedRequestContext actor,ProjectRef project,UUID id){
  authorize(actor,project);tx.executeWithoutResult(s->{var batch=batch(actor,project,id,true);if(batch.state().equals("CANCELLED"))return;if(!batch.state().equals("PREVIEW"))throw new RequirementConflictException();jdbc.update("UPDATE requirement_excel_batches SET state='CANCELLED' WHERE id=?",id.toString());jdbc.update("DELETE FROM requirement_excel_rows WHERE batch_id=?",id.toString());});
 }
 public Preview confirm(TrustedRequestContext actor,ProjectRef project,UUID id,UUID request){
  authorize(actor,project);if(request==null)throw new IllegalArgumentException("缺少请求编号");
  try{return tx.execute(s->{var batch=batch(actor,project,id,true);if(batch.state().equals("COMMITTED")){if(!request.toString().equals(batch.request()))throw new RequirementConflictException();return new Preview(id,batch.state(),rows(project,id));}if(!batch.state().equals("PREVIEW") || batch.expired())throw new RequirementConflictException();var values=rows(project,id);if(values.isEmpty())throw new RequirementConflictException();jdbc.update("INSERT INTO requirement_excel_confirmations VALUES (?,?)",contentHash(project,values),id.toString());for(var v:values){jdbc.update("INSERT INTO requirement_heads (id,tenant_id,project_id,current_version) VALUES (?,?,?,?)",v.id().toString(),project.tenantId().value(),project.localId(),1);jdbc.update("INSERT INTO requirement_versions VALUES (?,?,?,?)",v.id().toString(),1,v.title(),v.description());}jdbc.update("UPDATE requirement_excel_batches SET state='COMMITTED',confirm_request_id=?,confirmed_at=UTC_TIMESTAMP(6) WHERE id=?",request.toString(),id.toString());return new Preview(id,"COMMITTED",values);});}catch(org.springframework.dao.DuplicateKeyException duplicate){throw new RequirementConflictException();}
 }
}
