package com.yunect.devflow.app;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.local.LocalAccountBootstrap;
import com.yunect.devflow.security.local.LocalAccountStore;
import com.yunect.devflow.security.local.LocalApiKeyService;
import com.yunect.devflow.tenant.internal.JdbcTenantBootstrap;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.junit.jupiter.api.Assertions.*;

/** Disposable local HTTP server used by the separate msgFlow contract test. */
@EnabledIfSystemProperty(named="devflow.directory-network-harness",matches="true")
class OpenDirectoryNetworkHarnessTest {
 @Test void servesDirectoryUntilConsumerFinishes() throws Exception {
  Path directory=Path.of(System.getenv("DEVFLOW_DIRECTORY_TEST_DIR"));
  try(var db=new MySQLContainer("mysql:8.4.13").withDatabaseName("directory_test").withUsername("directory_test").withPassword("temporary_test_password")){
   db.start();
   try(var app=new SpringApplicationBuilder(DevFlowApplication.class).properties(Map.of(
     "server.port","0","server.address","127.0.0.1","spring.datasource.url",db.getJdbcUrl(),"spring.datasource.username",db.getUsername(),"spring.datasource.password",db.getPassword(),
     "devflow.local-auth.enabled","true","yun.oidc.mode","off","devflow.authorization.mode","database","devflow.project.api.enabled","true","devflow.work-item.api.enabled","true")).properties(Map.of("devflow.modules.test-management.enabled","true","devflow.requirement.api.enabled","true","devflow.modules.requirement.enabled","true")).run()){
    var data=app.getBean(DataSource.class);var id=UUID.randomUUID();
    new LocalAccountBootstrap(data,new LocalAccountStore(data,new Pbkdf2PasswordHasher())).createFirst(id,"directory-user","temporary-test-password-123".toCharArray());
    var tenant=new TenantId("directory-team");new JdbcTenantBootstrap(data).createFirst(tenant,"研发中心",new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true));
    var jdbc=new JdbcTemplate(data);jdbc.update("INSERT INTO project_catalog(tenant_id,project_id,name,creator_issuer,creator_subject,created_at) VALUES (?,?,?,?,?,UTC_TIMESTAMP(6))",tenant.value(),"demo","交付项目",LocalSecurityConfiguration.LOCAL_ISSUER,id.toString());
    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"demo",LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),"VIEW");
    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"demo",LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),"MANAGE_TEST_CASES");
    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"demo",LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),"CREATE_WORK_ITEM");
    jdbc.update("INSERT INTO project_grants VALUES (?,?,?,?,?)",tenant.value(),"demo",LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),"EDIT_REQUIREMENT");
    var caseId=UUID.randomUUID();var actor=new com.yunect.devflow.security.api.TrustedRequestContext(new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true),tenant,"network-test");
    app.getBean(com.yunect.devflow.test.internal.TestManagementService.class).create(actor,new com.yunect.devflow.project.api.ProjectRef(tenant,"demo"),caseId,"网络测试用例","步骤","预期",null,null);
    var issued=app.getBean(LocalApiKeyService.class).issue(id,"directory test",Set.of("work-items:read"),Duration.ofHours(1));
    var caseKey=app.getBean(LocalApiKeyService.class).issue(id,"case test",Set.of("test-cases:read"),Duration.ofHours(1));
    var writeKey=app.getBean(LocalApiKeyService.class).issue(id,"write test",Set.of("work-items:write"),Duration.ofHours(1));
    var requirementWriteKey=app.getBean(LocalApiKeyService.class).issue(id,"requirement write test",Set.of("requirements:write"),Duration.ofHours(1));
    var requirementReadKey=app.getBean(LocalApiKeyService.class).issue(id,"requirement read test",Set.of("requirements:read"),Duration.ofHours(1));
    int port=((ServletWebServerApplicationContext)app).getWebServer().getPort();
    var metadata=tools.jackson.databind.json.JsonMapper.shared().writeValueAsString(Map.of("origin","http://127.0.0.1:"+port,"key",issued.secret(),"caseKey",caseKey.secret(),"writeKey",writeKey.secret(),"requirementWriteKey",requirementWriteKey.secret(),"requirementReadKey",requirementReadKey.secret(),"caseId",caseId.toString()));
    Files.writeString(directory.resolve("ready.tmp"),metadata,StandardOpenOption.CREATE_NEW);Files.move(directory.resolve("ready.tmp"),directory.resolve("ready.json"),StandardCopyOption.ATOMIC_MOVE);
    long deadline=System.nanoTime()+Duration.ofMinutes(3).toNanos();
    while(!Files.exists(directory.resolve("done")) && System.nanoTime()<deadline)Thread.sleep(200);
    assertTrue(Files.exists(directory.resolve("done")),"consumer did not finish");
   }
  }
 }
}
