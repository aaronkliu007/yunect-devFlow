package com.yunect.devflow.attachment.internal;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yunect.foundation.file.FileUpload;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class ScopedFileStorageTest {
 @TempDir Path root;
 @Test void isolatesProjectsAndRejectsUnsafeContent() throws Exception {
  var files=new ScopedFileStorage(root,1024);
  var project=new ProjectRef(new TenantId("tenant"),"project");var other=new ProjectRef(new TenantId("tenant"),"other");
  var ref=files.store(project,FileUpload.fromBytes("notes.txt","text/plain","hello".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
  try(var stream=files.open(project,ref)){assertEquals("hello",new String(stream.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
  assertThrows(RuntimeException.class,()->files.open(other,ref));
  assertThrows(RuntimeException.class,()->files.delete(other,ref));
  try(var stream=files.open(project,ref)){assertEquals("hello",new String(stream.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
  assertThrows(RuntimeException.class,()->files.store(project,FileUpload.fromBytes("unsafe.txt","text/plain",new byte[]{0,1,2})));
  files.delete(project,ref);assertThrows(RuntimeException.class,()->files.open(project,ref));
 }
}
