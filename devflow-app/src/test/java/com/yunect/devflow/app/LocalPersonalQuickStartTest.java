package com.yunect.devflow.app;

import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.local.*;
import com.yunect.devflow.tenant.internal.JdbcTenantBootstrap;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers class LocalPersonalQuickStartTest {
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("quick_start").withUsername("quick_start").withPassword("test_password");
 @Test void locallyAuthenticatedUserStartsAssignedWorkWithIdempotentStatusRequest(){
  new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class)
   .withPropertyValues("spring.datasource.url="+DB.getJdbcUrl(),"spring.datasource.username="+DB.getUsername(),"spring.datasource.password="+DB.getPassword(),"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
    "devflow.local-auth.enabled=true","yun.oidc.mode=off","devflow.authorization.mode=database","devflow.project.api.enabled=true","devflow.work-item.api.enabled=true","devflow.modules.personal-workbench.enabled=true")
   .run(context->{assertThat(context).hasNotFailed();var source=context.getBean(DataSource.class);var user=UUID.randomUUID();
    new LocalAccountBootstrap(source,new LocalAccountStore(source,new Pbkdf2PasswordHasher())).createFirst(user,"quick-user","Local-test-2026".toCharArray());
    new JdbcTenantBootstrap(source).createFirst(new TenantId("quick-team"),"Team",new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,user.toString(),true));
    var mvc=MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    var login=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"quick-user\",\"password\":\"Local-test-2026\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String token=com.jayway.jsonpath.JsonPath.read(login,"$.token");String bearer="Bearer "+token;
    mvc.perform(post("/api/v1/tenants/quick-team/projects").header("Authorization",bearer).contentType(MediaType.APPLICATION_JSON).content("{\"projectId\":\"project\",\"name\":\"Project\"}")).andExpect(status().isOk());
    var id=UUID.randomUUID();String base="/api/v1/tenants/quick-team/projects/project",item=base+"/work-items/"+id;
    mvc.perform(post(base+"/work-items").header("Authorization",bearer).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+id+"\",\"title\":\"Work\"}")).andExpect(status().isOk());
    mvc.perform(put(item+"/assignee").header("Authorization",bearer).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1,\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+user+"\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.version").value(2));
    mvc.perform(get(base+"/my-permissions").header("Authorization",bearer)).andExpect(status().isOk()).andExpect(jsonPath("$.result").isArray());
    mvc.perform(get(item).header("Authorization",bearer)).andExpect(status().isOk()).andExpect(jsonPath("$.result.assigneeSubject").value(user.toString())).andExpect(jsonPath("$.result.status").value("TODO"));
    mvc.perform(get(base+"/work-item-workflows/TASK").header("Authorization",bearer)).andExpect(status().isOk()).andExpect(jsonPath("$.result.edges").isArray());
    var request=UUID.randomUUID();String body="{\"expectedVersion\":2,\"status\":\"IN_PROGRESS\",\"requestId\":\""+request+"\"}";
    mvc.perform(patch(item+"/status").header("Authorization",bearer).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("IN_PROGRESS"));
    mvc.perform(patch(item+"/status").header("Authorization",bearer).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("IN_PROGRESS"));
    mvc.perform(get(item).header("Authorization",bearer)).andExpect(status().isOk()).andExpect(jsonPath("$.result.status").value("IN_PROGRESS"));
    mvc.perform(get(item)).andExpect(status().isUnauthorized());
   });
 }
}
