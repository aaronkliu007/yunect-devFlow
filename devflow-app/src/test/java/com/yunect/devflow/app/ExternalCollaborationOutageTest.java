package com.yunect.devflow.app;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.local.LocalAccountBootstrap;
import com.yunect.devflow.security.local.LocalAccountStore;
import com.yunect.devflow.tenant.internal.JdbcTenantBootstrap;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Optional collaboration failure must not prevent the independent local work flow. */
@Testcontainers class ExternalCollaborationOutageTest {
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("offline_collab").withUsername("offline_collab").withPassword("test_password");
 @Test void unavailableMsgFlowDoesNotPreventLocalWork() {
  new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class)
   .withPropertyValues("spring.datasource.url="+DB.getJdbcUrl(),"spring.datasource.username="+DB.getUsername(),"spring.datasource.password="+DB.getPassword(),"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
    "devflow.local-auth.enabled=true","yun.oidc.mode=off","devflow.authorization.mode=database","devflow.project.api.enabled=true","devflow.work-item.api.enabled=true",
    "devflow.msgflow.open-api.enabled=true","devflow.msgflow.open-api.origin=https://unavailable.invalid","devflow.msgflow.open-api.key=test-offline-key")
   .run(context->{
    assertThat(context).hasNotFailed();var source=context.getBean(DataSource.class);var account=UUID.randomUUID();
    new LocalAccountBootstrap(source,new LocalAccountStore(source,new Pbkdf2PasswordHasher())).createFirst(account,"offline-user","DevFlow-test-2026".toCharArray());
    new JdbcTenantBootstrap(source).createFirst(new TenantId("team"),"Team",new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,account.toString(),true));
    var mvc=MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    var login=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"offline-user\",\"password\":\"DevFlow-test-2026\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String token=com.jayway.jsonpath.JsonPath.read(login,"$.token");
    mvc.perform(post("/api/v1/tenants/team/projects").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"projectId\":\"project\",\"name\":\"Project\"}")).andExpect(status().isOk());
    String path="/api/v1/tenants/team/projects/project/work-items";var id=UUID.randomUUID();
    mvc.perform(post(path).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+id+"\",\"title\":\"Independent task\",\"type\":\"TASK\"}")).andExpect(status().isOk());
    var grant=UUID.randomUUID();var secret="grant1-"+UUID.randomUUID();
    mvc.perform(post("/api/v1/tenants/team/projects/project/msgflow-discussions/preview").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+grant+"\",\"secret\":\""+secret+"\",\"mode\":\"create\"}")).andExpect(status().isServiceUnavailable());
    mvc.perform(get(path+"/"+id).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.title").value("Independent task"));
    mvc.perform(put(path+"/"+id+"/assignee").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+account+"\"}")).andExpect(status().isOk());
    mvc.perform(patch(path+"/"+id+"/status").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":2,\"status\":\"IN_PROGRESS\"}")).andExpect(status().isOk());
   });
  // A missing integration credential must disable that integration, not block local startup.
  new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class)
   .withPropertyValues("spring.datasource.url="+DB.getJdbcUrl(),"spring.datasource.username="+DB.getUsername(),"spring.datasource.password="+DB.getPassword(),"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
    "devflow.local-auth.enabled=true","yun.oidc.mode=off","devflow.authorization.mode=database","devflow.project.api.enabled=true","devflow.work-item.api.enabled=true",
    "devflow.msgflow.open-api.enabled=true","devflow.msgflow.open-api.origin=https://unavailable.invalid")
   .run(context->{
    assertThat(context).hasNotFailed();assertThat(context).doesNotHaveBean(MsgFlowDiscussionClient.class);assertThat(context).doesNotHaveBean(MsgFlowDiscussionController.class);
    var mvc=MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    var login=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"offline-user\",\"password\":\"DevFlow-test-2026\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String token=com.jayway.jsonpath.JsonPath.read(login,"$.token");
    mvc.perform(get("/api/v1/tenants/team/projects/project/work-items/page").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].title").value("Independent task"));
   });
 }
}
