package com.yunect.devflow.app;

import com.yunect.devflow.code.api.GitLabBindingPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GitLabBindingPathTest {
 @Test void pathUsesConfiguredModeAndBindingTenant(){
  var id=UUID.randomUUID();var binding=new GitLabBindingPort.Binding(id,new ProjectRef(new TenantId("acme"),"project"),UUID.randomUUID(),1,LocalDateTime.now(),null);
  assertEquals("/hooks/gitlab/"+id,GitLabBindingController.webhookPath("shared",binding));
  assertEquals("/hooks/gitlab/acme/"+id,GitLabBindingController.webhookPath("tenant-module",binding));
  assertThrows(IllegalStateException.class,()->GitLabBindingController.webhookPath("other",binding));
  assertFalse(new GitLabBindingController.IssuedView(binding,"secret", "path").toString().contains("secret=secret"));
 }
}
