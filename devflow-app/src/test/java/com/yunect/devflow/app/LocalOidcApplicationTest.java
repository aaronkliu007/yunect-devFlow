package com.yunect.devflow.app;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.local.LocalAccountBootstrap;
import com.yunect.devflow.security.local.LocalAccountStore;
import com.yunect.devflow.tenant.internal.JdbcTenantBootstrap;
import com.yunect.devflow.testlocal.LocalOidcCompositionTest;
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
import org.yunect.foundation.oidc.TrustedOidcTransport;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers class LocalOidcApplicationTest {
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("auth_core").withUsername("auth_core").withPassword("test_password");
 @Test void applicationKeepsLocalWorkAvailableAndEnforcesExternalMembership() {
  LocalOidcCompositionTest.Web.JWKS_REQUESTS.set(0);
  new WebApplicationContextRunner().withUserConfiguration(DevFlowApplication.class)
   .withBean(TrustedOidcTransport.class,()->{try{return new LocalOidcCompositionTest.Web().controlledTransport();}catch(Exception e){throw new IllegalStateException(e);}})
   .withPropertyValues("spring.datasource.url="+DB.getJdbcUrl(),"spring.datasource.username="+DB.getUsername(),"spring.datasource.password="+DB.getPassword(),"spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
    "devflow.local-auth.enabled=true","yun.oidc.mode=resource-server","yun.oidc.external-security-chain=true","yun.oidc.issuer=https://identity.example.test","yun.oidc.audience=devflow","yun.oidc.jwk-set-uri=https://identity.example.test/oauth2/jwks",
    "devflow.authorization.mode=database","devflow.project.api.enabled=true","devflow.work-item.api.enabled=true","devflow.requirement.api.enabled=true","devflow.modules.requirement.enabled=true")
   .run(context->{
    assertThat(context).hasNotFailed();var source=context.getBean(DataSource.class);var id=UUID.randomUUID();
    new LocalAccountBootstrap(source,new LocalAccountStore(source,new Pbkdf2PasswordHasher())).createFirst(id,"local-user","DevFlow-test-2026".toCharArray());
    new JdbcTenantBootstrap(source).createFirst(new TenantId("local-team"),"Team",new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true));
    var mvc=MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    var result=mvc.perform(post("/api/local-auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"local-user\",\"password\":\"DevFlow-test-2026\"}"))
      .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String token=com.jayway.jsonpath.JsonPath.read(result,"$.token");
    mvc.perform(post("/api/v1/tenants/local-team/projects").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
      .content("{\"projectId\":\"project\",\"name\":\"Project\"}")).andExpect(status().isOk());
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/summary").header("Authorization","Bearer "+token)).andExpect(status().isOk());
    String requirements="/api/v1/tenants/local-team/projects/project/requirements",updates="/api/v1/tenants/local-team/projects/project/requirement-imports/updates",requirementId=UUID.randomUUID().toString();
    mvc.perform(post(requirements).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\""+requirementId+"\",\"title\":\"原需求\",\"description\":\"原说明\"}")).andExpect(status().isOk());
    var exported=mvc.perform(get(updates+"/template").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    byte[] edited;try(var workbook=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(exported));var bytes=new java.io.ByteArrayOutputStream()){workbook.getSheetAt(0).getRow(1).getCell(2).setCellValue("更新需求");workbook.write(bytes);edited=bytes.toByteArray();}
    var file=new org.springframework.mock.web.MockMultipartFile("file","updates.xlsx","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",edited);
    var preview=mvc.perform(multipart(updates).file(file).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.items[0].newTitle").value("更新需求")).andReturn().getResponse().getContentAsString();
    String batch=com.jayway.jsonpath.JsonPath.read(preview,"$.result.id"),request=UUID.randomUUID().toString();
    mvc.perform(post(updates+"/"+batch+"/confirm").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\""+request+"\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.result.state").value("COMMITTED"));
    mvc.perform(get(requirements+"/"+requirementId).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.result.title").value("更新需求"));
    assertThat(LocalOidcCompositionTest.Web.JWKS_REQUESTS.get()).isZero();
    var external=LocalOidcCompositionTest.Web.token("devflow","https://identity.example.test");
    mvc.perform(get("/api/v1/tenants/local-team/projects/project/summary").header("Authorization","Bearer "+external)).andExpect(status().isForbidden());
    mvc.perform(get(updates+"/template").header("Authorization","Bearer "+external)).andExpect(status().isForbidden());
    mvc.perform(post(updates+"/"+batch+"/confirm").header("Authorization","Bearer "+external).contentType(MediaType.APPLICATION_JSON).content("{\"requestId\":\""+request+"\"}")).andExpect(status().isForbidden());
    assertThat(LocalOidcCompositionTest.Web.JWKS_REQUESTS.get()).isPositive();
   });
 }
}
