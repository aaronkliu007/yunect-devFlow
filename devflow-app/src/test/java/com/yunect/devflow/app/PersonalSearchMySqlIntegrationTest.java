package com.yunect.devflow.app;

import com.yunect.devflow.design.internal.DesignArtifactSchemaMigrator;
import com.yunect.devflow.design.internal.DesignArtifactService;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.requirement.internal.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.test.internal.*;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Testcontainers
class PersonalSearchMySqlIntegrationTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13")
            .withDatabaseName("search_workflow").withUsername("search_user").withPassword("test_password");

    @Test void numericSearchAggregatesAuthorizedRealModuleDataAndHonorsRevocation() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        RequirementSchemaMigrator.migrate(ds);
        WorkItemSchemaMigrator.migrate(ds);
        TestManagementSchemaMigrator.migrate(ds);
        DesignArtifactSchemaMigrator.migrate(ds);
        var tenant = new TenantId("search-tenant");
        var project = new ProjectRef(tenant, "project");
        var other = new ProjectRef(tenant, "other");
        var user = new SubjectRef("issuer", "alice", true);
        var context = new TrustedRequestContext(user, tenant, "search");
        var access = new InMemoryProjectAccessService(new TenantBoundaryGuard());
        access.grant(user, project, Set.of(ProjectAction.VIEW, ProjectAction.EDIT_REQUIREMENT,
                ProjectAction.CREATE_WORK_ITEM, ProjectAction.MANAGE_TEST_CASES));
        access.grant(user, other, Set.of(ProjectAction.VIEW, ProjectAction.CREATE_WORK_ITEM));
        var requirements = new RequirementService(access, new JdbcRequirementStore(ds));
        var work = new JdbcWorkItemService(ds, access);
        var cases = new TestManagementService(ds, access, (a,p,id,version) -> {});
        var designs = new DesignArtifactService(ds, access, (a,p,id,version) -> {});
        var requirement = UUID.randomUUID();
        var testCase = UUID.randomUUID();
        var design = UUID.randomUUID();
        requirements.create(context, requirement, project, "需求", "");
        var task = work.create(context, new CreateWorkItemCommand(project, "任务"));
        var bug = work.create(context, new CreateWorkItemCommand(project, "缺陷", WorkItemType.DEFECT));
        work.create(context, new CreateWorkItemCommand(other, "其他项目任务"));
        cases.create(context, project, testCase, "用例", "步骤", "预期", null, null);
        designs.create(context, project, design, requirement, 1, "设计", "https://example.test/design", "");
        var jdbc = new JdbcTemplate(ds);
        jdbc.update("UPDATE requirement_heads SET public_number=123 WHERE id=?", requirement.toString());
        jdbc.update("UPDATE work_items SET public_number=123456 WHERE id=?", task.id().value().toString());
        jdbc.update("UPDATE work_items SET public_number=123 WHERE id=?", bug.id().value().toString());
        jdbc.update("UPDATE test_case_heads SET public_number=123 WHERE id=?", testCase.toString());
        jdbc.update("UPDATE design_artifact_heads SET public_number=123 WHERE id=?", design.toString());
        var identities = mock(OidcContextFactory.class);
        var contexts = mock(ProjectContextFactory.class);
        var memberships = mock(TenantMembershipDirectoryPort.class);
        var projects = mock(ProjectDirectoryPort.class);
        var invitations = mock(ProjectInvitationPort.class);
        var auth = mock(JwtAuthenticationToken.class);
        when(contexts.forProject(auth, project)).thenReturn(context);
        when(projects.get(context, project)).thenReturn(new ProjectSummary(project, "项目"));
        var controller = new PersonalSearchController(identities, contexts, memberships, projects, invitations,
                Optional.of(requirements), Optional.of(work), Optional.of(cases), Optional.of(designs), true, true, true, true);
        var result = controller.search(auth, "000123", null, tenant.value(), project.localId());
        assertFalse(result.incomplete());
        assertEquals(Set.of("REQ-00123", "TASK-123456", "BUG-00123", "CASE-00123", "DESIGN-00123"),
                result.groups().stream().flatMap(group -> group.items().stream()).map(PersonalSearchController.Hit::code).collect(java.util.stream.Collectors.toSet()));
        for (var expected : Map.of("REQ-23", "REQ-00123", "TASK-345", "TASK-123456", "BUG-23", "BUG-00123", "CASE-23", "CASE-00123", "DESIGN-23", "DESIGN-00123").entrySet()) {
            var typed = controller.search(auth, expected.getKey(), null, tenant.value(), project.localId());
            assertFalse(typed.incomplete());
            assertEquals(Set.of(expected.getValue()), typed.groups().stream().flatMap(group -> group.items().stream())
                    .map(PersonalSearchController.Hit::code).collect(java.util.stream.Collectors.toSet()), expected.getKey());
        }
        assertTrue(controller.search(auth,"0",null,tenant.value(),project.localId()).groups().isEmpty());
        var zeroReq=UUID.randomUUID();var zeroCase=UUID.randomUUID();var zeroDesign=UUID.randomUUID();
        requirements.create(context,zeroReq,project,"需求","");var zeroTask=work.create(context,new CreateWorkItemCommand(project,"任务"));var zeroBug=work.create(context,new CreateWorkItemCommand(project,"缺陷",WorkItemType.DEFECT));
        cases.create(context,project,zeroCase,"用例","步骤","预期",null,null);designs.create(context,project,zeroDesign,requirement,1,"设计","https://example.test/design","");
        jdbc.update("UPDATE requirement_heads SET public_number=120 WHERE id=?",zeroReq.toString());jdbc.update("UPDATE work_items SET public_number=120 WHERE id=?",zeroTask.id().value().toString());jdbc.update("UPDATE work_items SET public_number=1200 WHERE id=?",zeroBug.id().value().toString());jdbc.update("UPDATE test_case_heads SET public_number=120 WHERE id=?",zeroCase.toString());jdbc.update("UPDATE design_artifact_heads SET public_number=120 WHERE id=?",zeroDesign.toString());
        var zeroResult=controller.search(auth,"0",null,tenant.value(),project.localId());assertFalse(zeroResult.incomplete());
        assertEquals(Set.of("REQ-00120","TASK-00120","BUG-01200","CASE-00120","DESIGN-00120"),zeroResult.groups().stream().flatMap(group->group.items().stream()).map(PersonalSearchController.Hit::code).collect(java.util.stream.Collectors.toSet()));
        for(var expected:Map.of("REQ-0","REQ-00120","TASK-0","TASK-00120","BUG-0","BUG-01200","CASE-0","CASE-00120","DESIGN-0","DESIGN-00120").entrySet()){
            var typed=controller.search(auth,expected.getKey(),null,tenant.value(),project.localId());assertFalse(typed.incomplete());assertEquals(Set.of(expected.getValue()),typed.groups().stream().flatMap(group->group.items().stream()).map(PersonalSearchController.Hit::code).collect(java.util.stream.Collectors.toSet()),expected.getKey());
        }
        access.revoke(user, project);
        var revoked = controller.search(auth, "000123", null, tenant.value(), project.localId());
        assertTrue(revoked.groups().isEmpty());
        assertTrue(revoked.incomplete());
    }
}
