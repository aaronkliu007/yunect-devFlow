package com.yunect.devflow.requirement.internal;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.*;
import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
@Testcontainers class RequirementMilestoneServiceTest {
 @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4.13").withDatabaseName("req_milestone").withUsername("testuser").withPassword("testpass");
 @Test void linksRequirementAndListsReferences(){var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());ProjectSchemaMigrator.migrate(ds);RequirementSchemaMigrator.migrate(ds);var tenant=new TenantId("t");var project=new ProjectRef(tenant,"p");var manager=new SubjectRef("iss","manager",true);var actor=new TrustedRequestContext(manager,tenant,"r");var access=new InMemoryProjectAccessService(new TenantBoundaryGuard());access.grant(manager,project,Set.of(ProjectAction.VIEW,ProjectAction.EDIT_REQUIREMENT,ProjectAction.MANAGE_PROJECT));var requirements=new RequirementService(access,new JdbcRequirementStore(ds));var milestones=new JdbcProjectMilestone(ds,access);var service=new RequirementMilestoneService(ds,access,requirements,milestones);var requirement=UUID.randomUUID();requirements.create(actor,requirement,project,"需求","");var milestone=UUID.randomUUID();milestones.create(actor,project,milestone,"上线",LocalDate.of(2026,12,1));var request=UUID.randomUUID();var link=service.change(actor,project,requirement,1,0,request,milestone,1L);assertEquals(link,service.change(actor,project,requirement,1,0,request,milestone,1L));assertEquals(requirement,service.references(actor,project,milestone,null,10).items().getFirst().id());assertEquals(1,service.history(actor,project,requirement,null,10).items().size());assertThrows(ProjectAccessDeniedException.class,()->service.get(actor,new ProjectRef(tenant,"other"),requirement));}
}
