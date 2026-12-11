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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers class ReleaseTestPlansWorkflowTest {
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("release_flow").withUsername("release_flow").withPassword("test_password");
 @Test void releasePlansFollowProjectPermissionsAndActualExecution() {
  new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class)
   .withPropertyValues("spring.datasource.url="+DB.getJdbcUrl(),"spring.datasource.username="+DB.getUsername(),"spring.datasource.password="+DB.getPassword(),"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver", "devflow.local-auth.enabled=true","yun.oidc.mode=off","devflow.authorization.mode=database","devflow.project.api.enabled=true","devflow.modules.test-management.enabled=true")
   .run(context->{
    assertThat(context).hasNotFailed();var source=context.getBean(DataSource.class);var user=UUID.randomUUID();
    new LocalAccountBootstrap(source,new LocalAccountStore(source,new Pbkdf2PasswordHasher())).createFirst(user,"release-owner","DevFlow-test-2026".toCharArray());
    var tenant=new TenantId("release-team");new JdbcTenantBootstrap(source).createFirst(tenant,"Team",new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,user.toString(),true));
    var mvc=MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    var login=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"release-owner\",\"password\":\"DevFlow-test-2026\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String token=com.jayway.jsonpath.JsonPath.read(login,"$.token"); String project="/api/v1/tenants/release-team/projects";
    for(String name:new String[]{"p","q"})mvc.perform(post(project).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"projectId\":\""+name+"\",\"name\":\""+name+"\"}")).andExpect(status().isOk());
    String root=project+"/p", cases=root+"/test-cases";var version=UUID.randomUUID();var plan=UUID.randomUUID();var caseId=UUID.randomUUID();
    mvc.perform(post(root+"/versions").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+version+"\",\"name\":\"v1\"}")).andExpect(status().isOk());
    mvc.perform(post(cases+"/plans").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+plan+"\",\"title\":\"Regression\"}")).andExpect(status().isOk());
    String links=root+"/versions/"+version+"/test-plans";
    var member=mvc.perform(post("/api/v1/tenants/release-team/local-members").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"reader\",\"password\":\"DevFlow-test-2026\"}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    String memberId=com.jayway.jsonpath.JsonPath.read(member,"$.id");
    mvc.perform(put(root+"/members/permissions").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+memberId+"\",\"permissions\":[\"VIEW\"],\"expectedRevision\":0}")).andExpect(status().isOk());
    var memberLogin=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"reader\",\"password\":\"DevFlow-test-2026\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String memberToken=com.jayway.jsonpath.JsonPath.read(memberLogin,"$.token");
    mvc.perform(get(links).header("Authorization","Bearer "+memberToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(0));
    mvc.perform(put(links+"/"+plan).header("Authorization","Bearer "+memberToken)).andExpect(status().isForbidden());
    mvc.perform(put(links+"/"+UUID.randomUUID()).header("Authorization","Bearer "+token)).andExpect(status().isConflict());
    mvc.perform(put(links+"/"+plan).header("Authorization","Bearer "+token)).andExpect(status().isOk());
    mvc.perform(put(links+"/"+plan).header("Authorization","Bearer "+token)).andExpect(status().isOk());
    mvc.perform(get(links).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(1)).andExpect(jsonPath("$.result[0].id").value(plan.toString()));
    mvc.perform(get(project+"/q/versions/"+version+"/test-plans").header("Authorization","Bearer "+token)).andExpect(status().is4xxClientError());
    mvc.perform(get(links)).andExpect(status().isUnauthorized());
    mvc.perform(post(cases).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+caseId+"\",\"title\":\"Case\",\"steps\":\"steps\",\"expected\":\"expected\"}")).andExpect(status().isOk());
    mvc.perform(post(cases+"/plans/"+plan+"/cases").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"caseId\":\""+caseId+"\",\"caseVersion\":1,\"expectedVersion\":1}")).andExpect(status().isOk());
    mvc.perform(post(cases+"/plans/"+plan+"/dispatch").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\""+UUID.randomUUID()+"\",\"expectedVersion\":2,\"assigneeIssuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"assigneeSubject\":\""+user+"\"}")).andExpect(status().isOk());
    mvc.perform(get(cases+"/plans/"+plan+"/execution-summary").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.pending").value(1)).andExpect(jsonPath("$.result.passed").value(0));
    var response=mvc.perform(get(cases+"/plans/"+plan+"/assignments/page").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String assignment=com.jayway.jsonpath.JsonPath.read(response,"$.result.items[0].id");
    mvc.perform(post(cases+"/assignments/"+assignment+"/execute").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+UUID.randomUUID()+"\",\"result\":\"FAIL\",\"notes\":\"Failed\"}")).andExpect(status().isOk());
    mvc.perform(get(cases+"/plans/"+plan+"/execution-summary").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.pending").value(0)).andExpect(jsonPath("$.result.failed").value(1));
    mvc.perform(get(links).header("Authorization","Bearer "+memberToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result[0].id").value(plan.toString()));
    mvc.perform(get(cases+"/plans/"+plan+"/execution-summary").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.failed").value(1));
    mvc.perform(get(cases+"/plans/"+plan+"/assignments/page").header("Authorization","Bearer "+memberToken)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items.length()").value(1));
    mvc.perform(delete(links+"/"+plan).header("Authorization","Bearer "+memberToken)).andExpect(status().isForbidden());
    mvc.perform(get(project+"/q/versions/"+version+"/test-plans").header("Authorization","Bearer "+memberToken)).andExpect(status().isForbidden());
    mvc.perform(put(root+"/members/permissions").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"issuer\":\""+LocalSecurityConfiguration.LOCAL_ISSUER+"\",\"subject\":\""+memberId+"\",\"permissions\":[],\"expectedRevision\":1}")).andExpect(status().isOk());
    mvc.perform(get(cases+"/plans/"+plan+"/execution-summary").header("Authorization","Bearer "+memberToken)).andExpect(status().isForbidden());
    mvc.perform(delete(links+"/"+plan).header("Authorization","Bearer "+token)).andExpect(status().isOk());
    mvc.perform(get(links).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.length()").value(0));
   });
 }
}
