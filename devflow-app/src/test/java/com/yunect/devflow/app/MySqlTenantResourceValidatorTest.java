package com.yunect.devflow.app;

import com.yunect.devflow.security.api.TenantId;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MySqlTenantResourceValidatorTest {
    private static DataSource source(String server, String schema, String account) throws Exception {
        var source = mock(DataSource.class);
        var connection = mock(Connection.class);
        var statement = mock(Statement.class);
        var result = mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT @@server_uuid, DATABASE(), CURRENT_USER()")).thenReturn(result);
        when(result.next()).thenReturn(true, false);
        when(result.getString(1)).thenReturn(server);
        when(result.getString(2)).thenReturn(schema);
        when(result.getString(3)).thenReturn(account);
        return source;
    }

    @Test void rejectsCaseVariantSchemasForDifferentTenants() throws Exception {
        var a = new TenantModuleDataSources.Key(new TenantId("team-a"), "project");
        var b = new TenantModuleDataSources.Key(new TenantId("team-b"), "project");
        assertThrows(IllegalStateException.class, () -> MySqlTenantResourceValidator.validate(Map.of(
                a, source("ABC-123", "TenantDb", "alice@%"),
                b, source("abc-123", "tenantdb", "bob@%"))));
    }

    @Test void rejectsCaseVariantSchemaOrSameAccountForControl() throws Exception {
        var key = new TenantModuleDataSources.Key(new TenantId("team-a"), "project");
        assertThrows(IllegalStateException.class, () -> MySqlTenantResourceValidator.validateControl(
                source("ABC-123", "CONTROL", "control@%"), Map.of(key, source("abc-123", "control", "module@%"))));
        assertThrows(IllegalStateException.class, () -> MySqlTenantResourceValidator.validateControl(
                source("ABC-123", "control", "same@%"), Map.of(key, source("abc-123", "tenant", "same@%"))));
    }

    @Test void rejectsReusedAccountAcrossCaseVariantServerIds() throws Exception {
        var a = new TenantModuleDataSources.Key(new TenantId("team-a"), "project");
        var b = new TenantModuleDataSources.Key(new TenantId("team-b"), "project");
        assertThrows(IllegalStateException.class, () -> MySqlTenantResourceValidator.validate(Map.of(
                a, source("ABC-123", "tenant_a", "shared@%"),
                b, source("abc-123", "tenant_b", "shared@%"))));
    }

    @Test void permitsDifferentDatabasesAndSameTenantModuleSchemas() throws Exception {
        var a = new TenantModuleDataSources.Key(new TenantId("team-a"), "project");
        var b = new TenantModuleDataSources.Key(new TenantId("team-a"), "work-item");
        assertDoesNotThrow(() -> MySqlTenantResourceValidator.validate(Map.of(
                a, source("ABC-123", "TenantDb", "alice@%"),
                b, source("abc-123", "tenantdb", "bob@%"))));
        assertDoesNotThrow(() -> MySqlTenantResourceValidator.validateControl(
                source("abc-123", "control", "control@%"), Map.of(a, source("abc-123", "tenant", "alice@%"))));
    }
}
