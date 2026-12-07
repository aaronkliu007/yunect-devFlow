package com.yunect.devflow.app;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;

/** Verifies resource identity only. It does not inspect grants, routing, or replica topology. */
final class MySqlTenantResourceValidator {
    private record SchemaIdentity(String server, String schema) {}
    private record AccountIdentity(String server, String account) {}

    private MySqlTenantResourceValidator() {}

    static void validate(Map<TenantModuleDataSources.Key, ? extends DataSource> sources) {
        Objects.requireNonNull(sources, "sources are required");
        if (sources.isEmpty()) throw new IllegalStateException("no tenant module data sources configured");
        var schemas = new HashSet<SchemaIdentity>();
        var accounts = new HashSet<AccountIdentity>();
        for (var entry : sources.entrySet()) {
            Objects.requireNonNull(entry.getKey(), "data source key is required");
            Objects.requireNonNull(entry.getValue(), "data source is required");
            try (var connection = entry.getValue().getConnection();
                 var statement = connection.createStatement();
                 var result = statement.executeQuery("SELECT @@server_uuid, DATABASE(), CURRENT_USER()")) {
                if (!result.next()) throw new IllegalStateException("database identity unavailable");
                var server = result.getString(1);
                var schema = result.getString(2);
                var account = result.getString(3);
                if (blank(server) || blank(schema) || blank(account) || result.next())
                    throw new IllegalStateException("database identity unavailable");
                if (!schemas.add(new SchemaIdentity(server, schema)))
                    throw new IllegalStateException("database schema assigned to multiple tenant modules");
                if (!accounts.add(new AccountIdentity(server, account)))
                    throw new IllegalStateException("database account assigned to multiple tenant modules");
            } catch (SQLException exception) {
                throw new IllegalStateException("unable to verify tenant module database identity", exception);
            }
        }
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
}
