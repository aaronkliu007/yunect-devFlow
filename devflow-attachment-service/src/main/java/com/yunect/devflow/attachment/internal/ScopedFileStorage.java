package com.yunect.devflow.attachment.internal;

import com.yunect.devflow.project.api.ProjectRef;
import org.yunect.foundation.file.*;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;

/** Storage scope is an isolation boundary, not a substitute for project authorization. */
final class ScopedFileStorage {
 private final FileStorage storage;
 ScopedFileStorage(Path root,long maxBytes){
  storage=new LocalFileStorage(root,FileUploadPolicy.defaults(maxBytes),(reference,context)->
   reference.scopeId().equals(context.scopeId()) ? AccessDecision.grant("scope matches") : AccessDecision.deny("scope mismatch"));
 }
 FileReference store(ProjectRef project,FileUpload upload){return storage.store(upload,new StorageContext(scope(project),"attachment-service"));}
 InputStream open(ProjectRef project,FileReference reference){return storage.open(reference,context(project));}
 void delete(ProjectRef project,FileReference reference){storage.delete(reference,context(project));}
 private AccessContext context(ProjectRef project){return new AccessContext("attachment-service",scope(project),Set.of());}
 private String scope(ProjectRef project){
  try{var digest=MessageDigest.getInstance("SHA-256");byte[] tenant=project.tenantId().value().getBytes(StandardCharsets.UTF_8);byte[] local=project.localId().getBytes(StandardCharsets.UTF_8);digest.update(java.nio.ByteBuffer.allocate(4).putInt(tenant.length).array());digest.update(tenant);digest.update(local);return "p-"+HexFormat.of().formatHex(digest.digest());}
  catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
 }
}
