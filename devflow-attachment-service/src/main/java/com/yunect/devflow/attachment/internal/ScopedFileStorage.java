package com.yunect.devflow.attachment.internal;

import com.yunect.devflow.project.api.ProjectRef;
import org.yunect.foundation.file.*;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;

/** Storage scope is an isolation boundary, not a substitute for project authorization. */
final class ScopedFileStorage {
 private final FileStorage storage;private final Path root;private final String namespace;
 ScopedFileStorage(Path root,long maxBytes){this(root,maxBytes,"");}
 ScopedFileStorage(Path root,long maxBytes,String namespace){
  if(namespace==null || (!namespace.isEmpty() && !namespace.matches("[a-z0-9-]{1,40}")))throw new IllegalArgumentException("invalid storage namespace");this.namespace=namespace;
  storage=new LocalFileStorage(root,FileUploadPolicy.defaults(maxBytes),(reference,context)->
   reference.scopeId().equals(context.scopeId()) ? AccessDecision.grant("scope matches") : AccessDecision.deny("scope mismatch"));
  try{this.root=root.toRealPath();}catch(IOException e){throw new IllegalStateException("storage root unavailable",e);}
 }
 FileReference store(ProjectRef project,UUID uploadId,FileUpload upload){return storage.store(upload,new StorageContext(scope(project,uploadId,namespace),"attachment-service"));}
 InputStream open(ProjectRef project,UUID uploadId,FileReference reference){return storage.open(reference,context(project,uploadId));}
 void delete(ProjectRef project,UUID uploadId,FileReference reference){storage.delete(reference,context(project,uploadId));}
 // Only call while holding the PENDING reservation row lock; never use for READY files.
 void clearPendingObjects(ProjectRef project,UUID uploadId){
  Path directory=root.resolve(scope(project,uploadId,namespace));
  try{
   if(!Files.exists(directory,LinkOption.NOFOLLOW_LINKS))return;
   if(!Files.isDirectory(directory,LinkOption.NOFOLLOW_LINKS) || !directory.toRealPath().getParent().equals(root))throw new IllegalStateException("invalid upload directory");
   try(var entries=Files.newDirectoryStream(directory)){for(var entry:entries){if(!Files.isRegularFile(entry,LinkOption.NOFOLLOW_LINKS))throw new IllegalStateException("unexpected upload object");Files.delete(entry);}}
   Files.delete(directory);
  }catch(IOException e){throw new IllegalStateException("cannot clean pending upload",e);}
 }
 private AccessContext context(ProjectRef project,UUID uploadId){return new AccessContext("attachment-service",scope(project,uploadId,namespace),Set.of());}
 static String scope(ProjectRef project,UUID uploadId){return scope(project,uploadId,"");}
 static String scope(ProjectRef project,UUID uploadId,String namespace){
  try{var digest=MessageDigest.getInstance("SHA-256");if(!namespace.isEmpty()){digest.update((byte)0xff);digest.update(namespace.getBytes(StandardCharsets.US_ASCII));digest.update((byte)0);}byte[] tenant=project.tenantId().value().getBytes(StandardCharsets.UTF_8);byte[] local=project.localId().getBytes(StandardCharsets.UTF_8);digest.update(java.nio.ByteBuffer.allocate(4).putInt(tenant.length).array());digest.update(tenant);digest.update(java.nio.ByteBuffer.allocate(4).putInt(local.length).array());digest.update(local);digest.update(java.util.Objects.requireNonNull(uploadId).toString().getBytes(StandardCharsets.US_ASCII));return "p-"+HexFormat.of().formatHex(digest.digest());}
  catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
 }
}
