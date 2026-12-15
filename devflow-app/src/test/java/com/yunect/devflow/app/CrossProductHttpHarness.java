package com.yunect.devflow.app;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jwt.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import com.yunect.devflow.workitem.internal.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.web.bind.annotation.*;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

/** 仅供本机跨产品测试的独立服务，身份与项目授权为测试替身。 */
@EnabledIfSystemProperty(named="devflow.cross-product-harness",matches="true")
class CrossProductHttpHarness {
    private static DataSource testDataSource;
    private static final String CONTROL=UUID.randomUUID().toString();
    private static final ProjectRef PROJECT=new ProjectRef(new TenantId("tenant"),"project");
    private static final SubjectRef ALICE=new SubjectRef(DiscussionDraftSecurityTest.ISSUER,"employee",true);

    @Test void serveIndependentMsgFlowContractTest() throws Exception {
        String dir=System.getenv("DEVFLOW_CROSS_TEST_DIR");if(dir==null||dir.isBlank())throw new IllegalStateException("Missing test directory");
        var directory=Path.of(dir);if(!Files.isDirectory(directory))throw new IllegalStateException("Missing test directory");
        DiscussionDraftSecurityTest.active.set(true);DiscussionDraftSecurityTest.available.set(true);
        try(var mysql=new MySQLContainer("mysql:8.4.13").withDatabaseName("cross_product_test").withUsername("cross_test").withPassword("temporary_test_password")){
            mysql.start();var ds=new DriverManagerDataSource(mysql.getJdbcUrl(),mysql.getUsername(),mysql.getPassword());testDataSource=ds;
            WorkItemSchemaMigrator.migrate(ds);
            new ResourceDatabasePopulator(new ClassPathResource("db/discussion-draft/mysql/V1__discussion_draft.sql"),
                new ClassPathResource("db/discussion-draft/mysql/V2__discussion_draft_receipt.sql")).execute(ds);
            try(var app=new SpringApplicationBuilder(TestApplication.class).run(
                "--server.address=127.0.0.1","--server.port=0","--spring.flyway.enabled=false","--spring.main.banner-mode=off",
                "--devflow.discussion-draft.enabled=true","--devflow.work-item.api.enabled=true","--devflow.project.api.enabled=true","--yun.oidc.mode=resource-server",
                "--yun.oidc.issuer="+DiscussionDraftSecurityTest.ISSUER,"--yun.oidc.audience=devflow",
                "--yun.oidc.jwk-set-uri="+DiscussionDraftSecurityTest.ISSUER+"/jwks")) {
                var grants=app.getBean(InMemoryProjectAccessService.class);
                grants.grant(ALICE,PROJECT,Set.of(ProjectAction.VIEW,ProjectAction.CREATE_WORK_ITEM,ProjectAction.UPDATE_WORK_ITEM));
                int port=app.getEnvironment().getRequiredProperty("local.server.port",Integer.class);String bearer=token();
                var origin=URI.create("http://127.0.0.1:"+port);
                var probe=HttpRequest.newBuilder(origin.resolve("/api/v1/tenants/tenant/projects/project/discussion-drafts/"+UUID.randomUUID()))
                    .header("Authorization","Bearer "+bearer).header("Content-Type","application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString("{\"text\":\"probe\",\"conversationId\":\"room\",\"messageIds\":[\"m1\"]}")).build();
                assertEquals(204,HttpClient.newHttpClient().send(probe,HttpResponse.BodyHandlers.discarding()).statusCode(),"Embedded DevFlow HTTP fixture authentication");
                var metadata=Map.of("serverType","embedded-servlet","port",port,"token",bearer,"control",CONTROL,
                    "jwks",new JWKSet(DiscussionDraftSecurityTest.KEY.toPublicJWK()).toString());
                var pending=directory.resolve("ready.tmp");
                Files.writeString(pending,tools.jackson.databind.json.JsonMapper.shared().writeValueAsString(metadata),StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
                Files.move(pending,directory.resolve("ready.json"),StandardCopyOption.ATOMIC_MOVE);
                long deadline=System.nanoTime()+Duration.ofMinutes(3).toNanos();
                while(!Files.exists(directory.resolve("done"))&&System.nanoTime()<deadline)Thread.sleep(200);
                if(!Files.exists(directory.resolve("done")))throw new IllegalStateException("Cross-product test timed out");
            }finally{testDataSource=null;}
        }
    }
    private static String token() throws Exception {
        var now=Instant.now();var claims=new JWTClaimsSet.Builder().issuer(DiscussionDraftSecurityTest.ISSUER).subject("employee").audience("devflow")
            .claim("tenant_id","tenant").claim("sid","session-a").claim("client_id","test-client").jwtID(UUID.randomUUID().toString())
            .issueTime(Date.from(now.minusSeconds(1))).expirationTime(Date.from(now.plusSeconds(240))).build();
        var signed=new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).type(new JOSEObjectType("at+jwt")).keyID("key").build(),claims);
        signed.sign(new RSASSASigner(DiscussionDraftSecurityTest.KEY));return signed.serialize();
    }
    @Configuration(proxyBeanMethods=false)
    @EnableAutoConfiguration(exclude=DataSourceAutoConfiguration.class)
    @Import({DiscussionDraftSecurityTest.Fixture.class,DiscussionDraftRealWorkItemHttpTest.RealCompletion.class,CrossPorts.class})
    static class TestApplication {
        @Bean @Primary DataSource realDataSource(){return Objects.requireNonNull(testDataSource);}
    }
    @Configuration(proxyBeanMethods=false) @Import({WorkItemDiscussionAccessController.class,ProjectController.class,ProjectExceptionHandler.class}) static class CrossPorts {
        @Bean @Primary WorkItemQueryService realQueries(DataSource source,InMemoryProjectAccessService access){return new JdbcWorkItemService(source,access);}
        @Bean com.yunect.devflow.security.oidc.OidcContextFactory projectIdentities(){
            TenantRegistryPort tenants=id->Optional.of(new TenantRecord(id,"test",TenantStatus.ACTIVE,Instant.EPOCH,Instant.EPOCH));
            TenantMembershipPort members=(subject,tenant)->"tenant".equals(tenant.value());
            return new com.yunect.devflow.security.oidc.OidcContextFactory(tenants,members);
        }
        @Bean ProjectDirectoryPort projectDirectory(){
            var directory=org.mockito.Mockito.mock(ProjectDirectoryPort.class);
            org.mockito.Mockito.when(directory.listPage(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.isNull(),org.mockito.ArgumentMatchers.eq(20)))
                .thenReturn(new ProjectPage(List.of(new ProjectSummary(PROJECT,"测试项目")),null));
            return directory;
        }
        @Bean CrossControl crossControl(InMemoryProjectAccessService access){return new CrossControl(access);}
    }
    @RestController static class CrossControl {
        private final InMemoryProjectAccessService grants;
        CrossControl(InMemoryProjectAccessService grants){this.grants=grants;}
        @PostMapping("/api/v1/__fixture/revoke") ResponseEntity<Void> revoke(@RequestHeader(value="X-Test-Control",required=false) String control){
            if(!CONTROL.equals(control))return ResponseEntity.notFound().build();grants.revoke(ALICE,PROJECT);return ResponseEntity.noContent().build();
        }
    }
}
