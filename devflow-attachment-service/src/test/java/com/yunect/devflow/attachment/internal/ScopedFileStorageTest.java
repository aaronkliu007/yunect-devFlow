package com.yunect.devflow.attachment.internal;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yunect.foundation.file.FileUpload;
import java.nio.file.Path;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class ScopedFileStorageTest {
 @TempDir Path root;
 @Test void isolatesEvidenceFromRequirementFilesEvenWhenIdentifiersMatch() throws Exception {
  var project=new ProjectRef(new TenantId("tenant"),"project");var id=UUID.randomUUID();var upload=FileUpload.fromBytes("notes.txt","text/plain","hello".getBytes(java.nio.charset.StandardCharsets.UTF_8));
  var requirements=new ScopedFileStorage(root,1024);var evidence=new ScopedFileStorage(root,1024,"test-evidence");var ref=requirements.store(project,id,upload);var evidenceRef=evidence.store(project,id,upload);
  assertNotEquals(ref.scopeId(),evidenceRef.scopeId());assertThrows(RuntimeException.class,()->evidence.open(project,id,ref));evidence.clearPendingObjects(project,id);try(var in=requirements.open(project,id,ref)){assertEquals(5,in.readAllBytes().length);}
 }
 @Test void isolatesProjectsAndRejectsUnsafeContent() throws Exception {
  var files=new ScopedFileStorage(root,1024);
  var project=new ProjectRef(new TenantId("tenant"),"project");var other=new ProjectRef(new TenantId("tenant"),"other");
  var upload=UUID.randomUUID();var ref=files.store(project,upload,FileUpload.fromBytes("notes.txt","text/plain","hello".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
  try(var stream=files.open(project,upload,ref)){assertEquals("hello",new String(stream.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
  assertThrows(RuntimeException.class,()->files.open(other,upload,ref));assertThrows(RuntimeException.class,()->files.open(project,UUID.randomUUID(),ref));
  assertThrows(RuntimeException.class,()->files.delete(other,upload,ref));
  try(var stream=files.open(project,upload,ref)){assertEquals("hello",new String(stream.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
  assertThrows(RuntimeException.class,()->files.store(project,upload,FileUpload.fromBytes("unsafe.txt","text/plain",new byte[]{0,1,2})));
  files.delete(project,upload,ref);assertThrows(RuntimeException.class,()->files.open(project,upload,ref));
 }
 @Test void removesOnlyObjectsForTheAbandonedUpload() throws Exception {
  var files=new ScopedFileStorage(root,1024);var project=new ProjectRef(new TenantId("tenant"),"project");var abandoned=UUID.randomUUID();var kept=UUID.randomUUID();var upload=FileUpload.fromBytes("notes.txt","text/plain","hello".getBytes(java.nio.charset.StandardCharsets.UTF_8));var removed=files.store(project,abandoned,upload);var retained=files.store(project,kept,upload);
  files.clearPendingObjects(project,abandoned);files.clearPendingObjects(project,abandoned);
  assertThrows(RuntimeException.class,()->files.open(project,abandoned,removed));try(var in=files.open(project,kept,retained)){assertEquals(5,in.readAllBytes().length);}
 }
}
