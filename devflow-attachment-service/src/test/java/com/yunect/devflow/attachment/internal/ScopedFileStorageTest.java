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
 @Test void storesOfficeAttachmentsInBothBusinessScopesAndRejectsIncorrectMime() throws Exception {
  var project=new ProjectRef(new TenantId("tenant"),"project");
  String[][] types={{"docx","application/vnd.openxmlformats-officedocument.wordprocessingml.document","word/document.xml"},{"pptx","application/vnd.openxmlformats-officedocument.presentationml.presentation","ppt/presentation.xml"}};
  for(var namespace:new String[]{"requirements","test-evidence"}) for(var type:types){
   var bytes=new java.io.ByteArrayOutputStream();try(var zip=new java.util.zip.ZipOutputStream(bytes)){for(var name:new String[]{"[Content_Types].xml",type[2]}){zip.putNextEntry(new java.util.zip.ZipEntry(name));zip.write("content".getBytes(java.nio.charset.StandardCharsets.UTF_8));zip.closeEntry();}}
   var storage=namespace.equals("requirements")?new ScopedFileStorage(root,4096):new ScopedFileStorage(root,4096,namespace);var id=UUID.randomUUID();var upload=FileUpload.fromBytes("sample."+type[0],type[1],bytes.toByteArray());var ref=storage.store(project,id,upload);
   try(var in=storage.open(project,id,ref)){assertArrayEquals(bytes.toByteArray(),in.readAllBytes());}
   assertThrows(RuntimeException.class,()->storage.store(project,UUID.randomUUID(),FileUpload.fromBytes("sample."+type[0],"text/plain",bytes.toByteArray())));
  }
 }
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
