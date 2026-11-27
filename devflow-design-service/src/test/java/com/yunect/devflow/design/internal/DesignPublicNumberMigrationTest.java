package com.yunect.devflow.design.internal;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.*;
import java.util.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class DesignPublicNumberMigrationTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("design_upgrade").withUsername("design_upgrade").withPassword("test_password");
 @Test void upgradesExistingArtifactsAndKeepsNumbersStableAcrossRevision(){
  var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());
  Flyway.configure().dataSource(ds).locations("classpath:db/migration/design_artifact").table("flyway_design_artifact_history").target("3").load().migrate();
  var jdbc=new JdbcTemplate(ds);var req=UUID.randomUUID();var one=UUID.randomUUID();var two=UUID.randomUUID();
  for(var id:List.of(one,two)){
   jdbc.update("INSERT INTO design_artifact_heads (id,tenant_id,project_id,requirement_id,current_version,creator_issuer,creator_subject) VALUES (?,?,?,?,1,?,?)",id.toString(),"t","p",req.toString(),"issuer","alice");
   jdbc.update("INSERT INTO design_artifact_versions (artifact_id,version,requirement_version,title,url,notes,actor_issuer,actor_subject,created_at) VALUES (?,1,1,?,?,?, ?,?,UTC_TIMESTAMP(6))",id.toString(),"旧成果","https://example.com","","issuer","alice");
  }
  DesignArtifactSchemaMigrator.migrate(ds);
  var user=new SubjectRef("issuer","alice",true);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var ctx=new TrustedRequestContext(user,tenant,"request");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(user,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT));
  var service=new DesignArtifactService(ds,access,(a,p,id,v)->{});long first=service.publicNumber(ctx,project,one),second=service.publicNumber(ctx,project,two);assertTrue(first>0);assertNotEquals(first,second);
  service.revise(ctx,project,one,1,req,1,"更新成果","https://example.com/new","");assertEquals(first,service.publicNumber(ctx,project,one));
  var fresh=UUID.randomUUID();service.create(ctx,project,fresh,req,1,"新成果","https://example.com/new","");long next=service.publicNumber(ctx,project,fresh);assertTrue(next>Math.max(first,second));
  assertEquals(one,service.searchArtifacts(ctx,project,null,100,"DESIGN-"+first).items().stream().filter(hit->hit.id().equals(one)).findFirst().orElseThrow().id());
 }
}
