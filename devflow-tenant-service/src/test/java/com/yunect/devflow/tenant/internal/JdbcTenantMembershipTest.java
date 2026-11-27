package com.yunect.devflow.tenant.internal;

import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcTenantMembershipTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.13").withDatabaseName("membership_test").withUsername("membership_test").withPassword("test_password");

    @Test void searchesOnlyActiveMembersInTheExplicitTenantUsingLiteralText() {
        var ds=new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());TenantSchemaMigrator.migrate(ds);
        var registry=new JdbcTenantRegistryRepository(ds);var jdbc=new JdbcTemplate(ds);var tenant=new TenantId("lookup-a");var other=new TenantId("lookup-b");registry.register(new RegisterTenantCommand(tenant,"一部"));registry.register(new RegisterTenantCommand(other,"二部"));
        jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)",tenant.value(),"issuer-a","user_01","ACTIVE");jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)",tenant.value(),"issuer-a","userX01","ACTIVE");jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)",tenant.value(),"issuer-a","user_02","SUSPENDED");jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)",other.value(),"issuer-b","user_03","ACTIVE");
        var store=new JdbcTenantMembershipRepository(ds);var context=new TrustedRequestContext(new SubjectRef("issuer-a","manager",true),tenant,"r");
        var found=store.searchMembers(context,tenant,"user_");assertEquals(java.util.List.of("user_01"),found.items().stream().map(TenantMemberCandidate::subject).toList());assertFalse(found.incomplete());
        assertThrows(TenantAccessDeniedException.class,()->store.searchMembers(context,other,"user"));assertThrows(IllegalArgumentException.class,()->store.searchMembers(context,tenant," "));
    }

    @Test void listsOnlyActiveTenantsOfTheExactAuthenticatedIdentity() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()); TenantSchemaMigrator.migrate(ds);
        var registry = new JdbcTenantRegistryRepository(ds); var jdbc = new JdbcTemplate(ds);
        var a = new TenantId("membership-a"); var b = new TenantId("membership-b"); var c = new TenantId("membership-c");
        registry.register(new RegisterTenantCommand(a,"研发一部")); registry.register(new RegisterTenantCommand(b,"研发二部")); registry.register(new RegisterTenantCommand(c,"停用部门"));
        jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", a.value(), "issuer", "Alice", "ACTIVE");
        jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", b.value(), "issuer", "alice", "ACTIVE");
        jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", c.value(), "issuer", "Alice", "ACTIVE");
        registry.updateStatus(c, TenantStatus.SUSPENDED);
        var store = new JdbcTenantMembershipRepository(ds);
        assertEquals(java.util.List.of(a), store.choices(new SubjectRef("issuer","Alice",true)).items().stream().map(TenantChoice::id).toList());
        assertEquals(java.util.List.of(b), store.choices(new SubjectRef("issuer","alice",true)).items().stream().map(TenantChoice::id).toList());
        assertTrue(store.choices(new SubjectRef("issuer","Alice",false)).items().isEmpty());
        jdbc.update("UPDATE tenant_memberships SET status='SUSPENDED' WHERE tenant_id=?", a.value());
        assertTrue(store.choices(new SubjectRef("issuer","Alice",true)).items().isEmpty());
    }

    @Test void tellsTheCallerWhenTenantChoicesAreIncomplete() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()); TenantSchemaMigrator.migrate(ds);
        var registry = new JdbcTenantRegistryRepository(ds); var jdbc = new JdbcTemplate(ds); var actor = new SubjectRef("issuer","many-tenants",true);
        for (int i = 0; i < 101; i++) { var id = new TenantId("many-" + i); registry.register(new RegisterTenantCommand(id,"组织" + i)); jdbc.update("INSERT INTO tenant_memberships VALUES (?,?,?,?)", id.value(), actor.issuer(), actor.subject(), "ACTIVE"); }
        var choices = new JdbcTenantMembershipRepository(ds).choices(actor);
        assertEquals(100, choices.items().size()); assertTrue(choices.incomplete());
        var store=new JdbcTenantMembershipRepository(ds);var first=store.choicesPage(actor,null,100);assertEquals(100,first.items().size());assertNotNull(first.nextCursor());var second=store.choicesPage(actor,first.nextCursor(),100);assertEquals(1,second.items().size());assertNull(second.nextCursor());assertTrue(store.choicesPage(new SubjectRef("issuer","other",true),null,100).items().isEmpty());assertTrue(store.choicesPage(new SubjectRef("issuer","many-tenants",false),null,100).items().isEmpty());
    }

    @Test void deniesAbsentSuspendedAndCaseMismatchedMemberships() {
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        TenantSchemaMigrator.migrate(ds);
        var tenant = new TenantId("team-a");
        new JdbcTenantRegistryRepository(ds).register(new RegisterTenantCommand(tenant, "部门"));
        var store = new JdbcTenantMembershipRepository(ds);
        var actor = new SubjectRef("https://issuer", "Alice", true);
        assertFalse(store.isAllowed(actor, tenant));
        var jdbc = new JdbcTemplate(ds);
        jdbc.update("INSERT INTO tenant_memberships (tenant_id, issuer, subject_id, status) VALUES (?,?,?,?)", tenant.value(), actor.issuer(), actor.subject(), "ACTIVE");
        assertTrue(store.isAllowed(actor, tenant));
        assertFalse(store.isAllowed(new SubjectRef(actor.issuer(), "alice", true), tenant));
        assertFalse(store.isAllowed(new SubjectRef(actor.issuer(), actor.subject(), false), tenant));
        jdbc.update("UPDATE tenant_memberships SET status='SUSPENDED' WHERE tenant_id=?", tenant.value());
        assertFalse(store.isAllowed(actor, tenant));
    }
}
