package com.yunect.devflow.attachment.internal;
import com.yunect.devflow.project.api.ProjectRef;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import javax.sql.DataSource;
import java.util.UUID;
import java.util.Objects;
import org.yunect.foundation.file.FileReference;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.function.Function;

/** Internal persistence only; callers must perform project and requirement authorization. */
final class AttachmentReservationStore {
 record Reservation(UUID id,UUID requirement,long requirementVersion,String filename,String contentType,long length,String sha256,String issuer,String subject,String status) {}
 private final JdbcTemplate jdbc;private final TransactionTemplate tx;
 AttachmentReservationStore(DataSource ds){jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));}
 Reservation reserve(ProjectRef project,UUID id,UUID requirement,long version,String filename,String type,long length,String sha,String issuer,String subject){
  if(project==null || id==null || requirement==null || version<1 || filename==null || filename.isBlank() || filename.length()>255 || type==null || type.isBlank() || type.length()>255 || length<0 || sha==null || !sha.matches("[0-9a-f]{64}") || issuer==null || issuer.isBlank() || issuer.length()>255 || subject==null || subject.isBlank() || subject.length()>255)throw new IllegalArgumentException("invalid attachment reservation");
  try{jdbc.update("INSERT INTO attachment_reservations (id,tenant_id,project_id,requirement_id,requirement_version,original_filename,content_type,content_length,sha256,creator_issuer,creator_subject,status,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,'PENDING',UTC_TIMESTAMP(6))",id.toString(),project.tenantId().value(),project.localId(),requirement.toString(),version,filename,type,length,sha,issuer,subject);}
  catch(DuplicateKeyException duplicate){/* The scoped lookup below verifies identity and payload. */}
  var rows=jdbc.query("SELECT requirement_id,requirement_version,original_filename,content_type,content_length,sha256,creator_issuer,creator_subject,status FROM attachment_reservations WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",(rs,n)->new Reservation(id,UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getString(3),rs.getString(4),rs.getLong(5),rs.getString(6),rs.getString(7),rs.getString(8),rs.getString(9)),id.toString(),project.tenantId().value(),project.localId());
  if(rows.size()!=1)throw new AttachmentConflictException();var row=rows.getFirst();if(!row.requirement().equals(requirement) || row.requirementVersion()!=version || !Objects.equals(row.filename(),filename) || !Objects.equals(row.contentType(),type) || row.length()!=length || !Objects.equals(row.sha256(),sha) || !Objects.equals(row.issuer(),issuer) || !Objects.equals(row.subject(),subject))throw new AttachmentConflictException();return row;
 }
 // The caller must hash the bytes read back from storage before confirmation.
 Reservation confirm(ProjectRef project,UUID id,FileReference reference,String actualSha){
  if(project==null || id==null || reference==null || actualSha==null || !actualSha.matches("[0-9a-f]{64}") || !reference.scopeId().equals(ScopedFileStorage.scope(project,id)) || !reference.ownerId().equals("attachment-service"))throw new IllegalArgumentException("invalid attachment reference");
  jdbc.update("UPDATE attachment_reservations SET status='READY',object_key=?,storage_scope=?,storage_owner=? WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND status='PENDING' AND BINARY original_filename=BINARY ? AND BINARY content_type=BINARY ? AND content_length=? AND BINARY sha256=BINARY ?",reference.key(),reference.scopeId(),reference.ownerId(),id.toString(),project.tenantId().value(),project.localId(),reference.originalFilename(),reference.contentType(),reference.length(),actualSha);
  var rows=jdbc.query("SELECT requirement_id,requirement_version,original_filename,content_type,content_length,sha256,creator_issuer,creator_subject,status,object_key,storage_scope,storage_owner FROM attachment_reservations WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",(rs,n)->{if(!"READY".equals(rs.getString(9)) || !Objects.equals(rs.getString(10),reference.key()) || !Objects.equals(rs.getString(11),reference.scopeId()) || !Objects.equals(rs.getString(12),reference.ownerId()))throw new AttachmentConflictException();return new Reservation(id,UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getString(3),rs.getString(4),rs.getLong(5),rs.getString(6),rs.getString(7),rs.getString(8),rs.getString(9));},id.toString(),project.tenantId().value(),project.localId());
  if(rows.size()!=1)throw new AttachmentConflictException();var row=rows.getFirst();if(!row.filename().equals(reference.originalFilename()) || !row.contentType().equals(reference.contentType()) || row.length()!=reference.length() || !row.sha256().equals(actualSha))throw new AttachmentConflictException();return row;
 }
 FileReference readyReference(ProjectRef project,UUID id){
  if(project==null || id==null)throw new IllegalArgumentException("invalid attachment query");
  var rows=jdbc.query("SELECT object_key,content_type,content_length,storage_scope,storage_owner,original_filename FROM attachment_reservations WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND status='READY'",(rs,n)->new FileReference(rs.getString(1),rs.getString(2),rs.getLong(3),rs.getString(4),rs.getString(5),rs.getString(6)),id.toString(),project.tenantId().value(),project.localId());
  if(rows.size()!=1 || !rows.getFirst().scopeId().equals(ScopedFileStorage.scope(project,id)))throw new AttachmentConflictException();return rows.getFirst();
 }
 void markDeleting(ProjectRef project,UUID id,UUID request,String issuer,String subject){
  if(request==null)throw new IllegalArgumentException("delete request required");
  try{jdbc.update("UPDATE attachment_reservations SET status='DELETING',delete_request_id=?,deleted_by_issuer=?,deleted_by_subject=? WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND status='READY'",request.toString(),issuer,subject,id.toString(),project.tenantId().value(),project.localId());}catch(DuplicateKeyException e){throw new AttachmentConflictException();}
  var rows=jdbc.query("SELECT status,delete_request_id,deleted_by_issuer,deleted_by_subject FROM attachment_reservations WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ?",(rs,n)->java.util.Set.of("DELETING","DELETED").contains(rs.getString(1)) && Objects.equals(request.toString(),rs.getString(2)) && Objects.equals(issuer,rs.getString(3)) && Objects.equals(subject,rs.getString(4)),id.toString(),project.tenantId().value(),project.localId());if(rows.size()!=1 || !rows.getFirst())throw new AttachmentConflictException();
 }
 FileReference deletingReference(ProjectRef project,UUID id){
  var rows=jdbc.query("SELECT object_key,content_type,content_length,storage_scope,storage_owner,original_filename FROM attachment_reservations WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND status='DELETING'",(rs,n)->new FileReference(rs.getString(1),rs.getString(2),rs.getLong(3),rs.getString(4),rs.getString(5),rs.getString(6)),id.toString(),project.tenantId().value(),project.localId());if(rows.size()!=1 || !rows.getFirst().scopeId().equals(ScopedFileStorage.scope(project,id)))throw new AttachmentConflictException();return rows.getFirst();
 }
 void markDeleted(ProjectRef project,UUID id){if(jdbc.update("UPDATE attachment_reservations SET status='DELETED',deleted_at=UTC_TIMESTAMP(6) WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND status='DELETING'",id.toString(),project.tenantId().value(),project.localId())!=1)throw new AttachmentConflictException();}
 void markCancelled(ProjectRef project,UUID id){if(jdbc.update("UPDATE attachment_reservations SET status='CANCELLED' WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND status='PENDING'",id.toString(),project.tenantId().value(),project.localId())!=1)throw new AttachmentConflictException();}
 RequirementAttachmentService.AttachmentPage list(ProjectRef project,UUID requirement,UUID after,int limit){
  if(project==null || requirement==null || limit<1 || limit>100)throw new IllegalArgumentException("invalid attachment query");
  var rows=jdbc.query("SELECT id,requirement_version,original_filename,content_type,content_length,creator_issuer,creator_subject,created_at FROM attachment_reservations WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND requirement_id=? AND status='READY' AND (? IS NULL OR id>?) ORDER BY id LIMIT ?",(rs,n)->new RequirementAttachmentService.Attachment(UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getString(3),rs.getString(4),rs.getLong(5),rs.getString(6),rs.getString(7),rs.getTimestamp(8).toLocalDateTime()),project.tenantId().value(),project.localId(),requirement.toString(),after==null?null:after.toString(),after==null?null:after.toString(),limit+1);boolean more=rows.size()>limit;var selected=more?rows.subList(0,limit):rows;return new RequirementAttachmentService.AttachmentPage(java.util.List.copyOf(selected),more?selected.getLast().id():null);
 }
 RequirementAttachmentService.PendingPage pending(ProjectRef project,UUID requirement,String issuer,String subject){
  var rows=jdbc.query("SELECT id,requirement_version,original_filename,content_length,status,delete_request_id FROM attachment_reservations WHERE BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? AND requirement_id=? AND ((status='PENDING' AND BINARY creator_issuer=BINARY ? AND BINARY creator_subject=BINARY ?) OR (status='DELETING' AND BINARY deleted_by_issuer=BINARY ? AND BINARY deleted_by_subject=BINARY ?)) ORDER BY created_at,id LIMIT 101",(rs,n)->new RequirementAttachmentService.Pending(UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getString(3),rs.getLong(4),rs.getString(5),rs.getString(6)==null?null:UUID.fromString(rs.getString(6))),project.tenantId().value(),project.localId(),requirement.toString(),issuer,subject,issuer,subject);return new RequirementAttachmentService.PendingPage(java.util.List.copyOf(rows.size()>100?rows.subList(0,100):rows),rows.size()>100);
 }
 <T> T withLock(ProjectRef project,UUID id,Function<Reservation,T> operation){
  if(project==null || id==null || operation==null)throw new IllegalArgumentException("invalid attachment lock");
  return tx.execute(status->{var rows=jdbc.query("SELECT requirement_id,requirement_version,original_filename,content_type,content_length,sha256,creator_issuer,creator_subject,status FROM attachment_reservations WHERE id=? AND BINARY tenant_id=BINARY ? AND BINARY project_id=BINARY ? FOR UPDATE",(rs,n)->new Reservation(id,UUID.fromString(rs.getString(1)),rs.getLong(2),rs.getString(3),rs.getString(4),rs.getLong(5),rs.getString(6),rs.getString(7),rs.getString(8),rs.getString(9)),id.toString(),project.tenantId().value(),project.localId());if(rows.size()!=1)throw new AttachmentConflictException();return operation.apply(rows.getFirst());});
 }
}
