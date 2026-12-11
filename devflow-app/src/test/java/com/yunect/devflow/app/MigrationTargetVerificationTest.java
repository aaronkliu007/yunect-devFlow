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

class MigrationTargetVerificationTest {
    private final TenantModuleDataSources.Key key = new TenantModuleDataSources.Key(new TenantId("team"), "requirement");

    @Test void acceptsDifferentAccountsPointingToTheSameDatabase() throws Exception {
        TenantModuleSchemaMigration.verifyTargets(Map.of(key, source("server", "requirements")),
                Map.of(key, source("server", "requirements")));
    }

    @Test void rejectsMismatchOrMissingRuntimeResourceBeforeMigration() throws Exception {
        var migration = source("server", "wrong_database");
        var runtime = source("server", "requirements");
        assertThrows(IllegalStateException.class, () -> TenantModuleSchemaMigration.verifyTargets(Map.of(key, migration), Map.of(key, runtime)));
        assertThrows(IllegalStateException.class, () -> TenantModuleSchemaMigration.verifyTargets(Map.of(key, migration), Map.of()));
    }

    private static DataSource source(String server, String schema) throws Exception {
        var source = mock(DataSource.class); var connection = mock(Connection.class);
        var statement = mock(Statement.class); var result = mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection); when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT @@server_uuid, DATABASE()" )).thenReturn(result);
        when(result.next()).thenReturn(true, false); when(result.getString(1)).thenReturn(server); when(result.getString(2)).thenReturn(schema);
        return source;
    }
}
