package com.yunect.devflow.attachment.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TrustedRequestContext;
import org.yunect.foundation.file.FileUpload;
import javax.sql.DataSource;
import java.io.InputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

public final class RequirementAttachmentService implements RequirementAttachmentOperations {
 public record Attachment(UUID id,long requirementVersion,String filename,String contentType,long length,String uploaderIssuer,String uploaderSubject,java.time.LocalDateTime createdAt){}
 public record AttachmentPage(java.util.List<Attachment> items,UUID nextCursor){}
 public record Download(String filename,String contentType,long length,InputStream content){}
 public record Pending(UUID id,long requirementVersion,String filename,long length,String status,UUID deleteRequestId){}
 public record PendingPage(java.util.List<Pending> items,boolean incomplete){}
 @FunctionalInterface public interface RequirementValidator {void validate(TrustedRequestContext actor,ProjectRef project,UUID id,long version);}
 private final AttachmentReservationStore reservations;private final ScopedFileStorage files;private final ProjectAccessPort access;private final RequirementValidator requirements;private final long maxBytes;
 public RequirementAttachmentService(DataSource ds,Path root,long maxBytes,ProjectAccessPort access,RequirementValidator requirements){this(ds,root,maxBytes,access,requirements,true);}
 public RequirementAttachmentService(DataSource ds,Path root,long maxBytes,ProjectAccessPort access,RequirementValidator requirements,boolean migrate){if(maxBytes<1)throw new IllegalArgumentException("invalid file size limit");if(migrate)AttachmentSchemaMigrator.migrate(ds);this.reservations=new AttachmentReservationStore(ds);this.files=new ScopedFileStorage(root,maxBytes);this.access=Objects.requireNonNull(access);this.requirements=Objects.requireNonNull(requirements);this.maxBytes=maxBytes;}
 private void authorize(TrustedRequestContext actor,ProjectRef project,boolean edit){access.requireAccess(actor,project,ProjectAction.VIEW);if(edit)access.requireAccess(actor,project,ProjectAction.EDIT_REQUIREMENT);}
 public UUID upload(TrustedRequestContext actor,ProjectRef project,UUID id,UUID requirement,long version,FileUpload upload){
  authorize(actor,project,true);if(id==null || upload==null || upload.length()>maxBytes)throw new IllegalArgumentException("invalid upload");requirements.validate(actor,project,requirement,version);String sha;try(var input=upload.openStream()){sha=hash(input,upload.length());}catch(IOException e){throw new IllegalStateException("cannot read upload",e);}
  reservations.reserve(project,id,requirement,version,upload.originalFilename(),upload.declaredContentType(),upload.length(),sha,actor.subject().issuer(),actor.subject().subject());
  return reservations.withLock(project,id,row->{authorize(actor,project,true);requirements.validate(actor,project,requirement,version);if(row.status().equals("READY"))return id;if(!row.status().equals("PENDING"))throw new AttachmentConflictException();files.clearPendingObjects(project,id);var ref=files.store(project,id,upload);String actual;try(var input=files.open(project,id,ref)){actual=hash(input,ref.length());}catch(IOException e){throw new IllegalStateException("cannot verify stored file",e);}authorize(actor,project,true);requirements.validate(actor,project,requirement,version);reservations.confirm(project,id,ref,actual);return id;});
 }
 public InputStream download(TrustedRequestContext actor,ProjectRef project,UUID id){
  return open(actor,project,id).content();
 }
 public Download open(TrustedRequestContext actor,ProjectRef project,UUID id){authorize(actor,project,false);return reservations.withLock(project,id,row->{authorize(actor,project,false);requirements.validate(actor,project,row.requirement(),row.requirementVersion());var ref=reservations.readyReference(project,id);try(var input=files.open(project,id,ref)){if(!row.sha256().equals(hash(input,ref.length())))throw new IllegalStateException("stored attachment integrity check failed");}catch(IOException e){throw new IllegalStateException("cannot verify stored file",e);}authorize(actor,project,false);requirements.validate(actor,project,row.requirement(),row.requirementVersion());return new Download(ref.originalFilename(),ref.contentType(),ref.length(),files.open(project,id,ref));});}
 public AttachmentPage list(TrustedRequestContext actor,ProjectRef project,UUID requirement,long version,UUID after,int limit){authorize(actor,project,false);requirements.validate(actor,project,requirement,version);return reservations.list(project,requirement,after,limit);}
 public PendingPage pending(TrustedRequestContext actor,ProjectRef project,UUID requirement,long version){authorize(actor,project,true);requirements.validate(actor,project,requirement,version);return reservations.pending(project,requirement,actor.subject().issuer(),actor.subject().subject());}
 public void delete(TrustedRequestContext actor,ProjectRef project,UUID id,UUID request){
  authorize(actor,project,true);if(id==null || request==null)throw new IllegalArgumentException("delete request required");
  reservations.withLock(project,id,row->{authorize(actor,project,true);requirements.validate(actor,project,row.requirement(),row.requirementVersion());reservations.markDeleting(project,id,request,actor.subject().issuer(),actor.subject().subject());return null;});
  reservations.withLock(project,id,row->{authorize(actor,project,true);requirements.validate(actor,project,row.requirement(),row.requirementVersion());reservations.markDeleting(project,id,request,actor.subject().issuer(),actor.subject().subject());if(row.status().equals("DELETED"))return null;var ref=reservations.deletingReference(project,id);files.delete(project,id,ref);reservations.markDeleted(project,id);return null;});
 }
 public void cancelPending(TrustedRequestContext actor,ProjectRef project,UUID id){authorize(actor,project,true);if(id==null)throw new IllegalArgumentException("upload id required");reservations.withLock(project,id,row->{authorize(actor,project,true);requirements.validate(actor,project,row.requirement(),row.requirementVersion());if(!row.issuer().equals(actor.subject().issuer()) || !row.subject().equals(actor.subject().subject()))throw new ProjectAccessDeniedException("not upload owner");if(row.status().equals("CANCELLED"))return null;if(!row.status().equals("PENDING"))throw new AttachmentConflictException();files.clearPendingObjects(project,id);reservations.markCancelled(project,id);return null;});}
 private String hash(InputStream stream,long expected){
  try{var digest=MessageDigest.getInstance("SHA-256");byte[] bytes=new byte[8192];long total=0;int count;while((count=stream.read(bytes))!=-1){total+=count;if(total>maxBytes)throw new IllegalArgumentException("file too large");digest.update(bytes,0,count);}if(total!=expected)throw new IllegalArgumentException("file length mismatch");return HexFormat.of().formatHex(digest.digest());}
  catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}catch(IOException e){throw new IllegalStateException("cannot hash file",e);}
 }
}
