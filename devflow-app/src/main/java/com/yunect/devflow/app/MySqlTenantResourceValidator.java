package com.yunect.devflow.app;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import javax.sql.DataSource;

/** Verifies resource identity only. It does not inspect grants, routing, or replica topology. */
final class MySqlTenantResourceValidator {
    private record SchemaIdentity(String server, String schema) {}

    private record AccountIdentity(String server, String account) {}
    private record Identity(String server, String schema, String account) {}

    private MySqlTenantResourceValidator() {}

    static void validate(Map<TenantModuleDataSources.Key, ? extends DataSource> sources) {
        Objects.requireNonNull(sources, "sources are required");
        if (sources.isEmpty()) throw new IllegalStateException("no tenant module data sources configured");
        var schemas = new HashMap<SchemaIdentity, com.yunect.devflow.security.api.TenantId>();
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
                var owner = schemas.putIfAbsent(
                        new SchemaIdentity(normalize(server), normalize(schema)), entry.getKey().tenant());
                if (owner != null && !owner.equals(entry.getKey().tenant()))
                    throw new IllegalStateException("database schema assigned to multiple tenants");
                if (!accounts.add(new AccountIdentity(normalize(server), account)))
                    throw new IllegalStateException("database account assigned to multiple tenant modules");
            } catch (SQLException exception) {
                throw new IllegalStateException("unable to verify tenant module database identity", exception);
            }
        }
    }

    static void validateControl(DataSource control, Map<TenantModuleDataSources.Key, ? extends DataSource> sources) {
        Objects.requireNonNull(control, "control source is required");
        Objects.requireNonNull(sources, "sources are required");
        if (sources.isEmpty()) throw new IllegalStateException("no tenant module data sources configured");
        var controlId = identify(control);
        for (var source : sources.values()) {
            var tenantId = identify(Objects.requireNonNull(source, "data source is required"));
            if (normalize(controlId.server()).equals(normalize(tenantId.server())) && normalize(controlId.schema()).equals(normalize(tenantId.schema())))
                throw new IllegalStateException("control and tenant databases must be separate");
            if (normalize(controlId.server()).equals(normalize(tenantId.server())) && controlId.account().equals(tenantId.account()))
                throw new IllegalStateException("control and tenant database accounts must be separate");
        }
    }

    private static Identity identify(DataSource source) {
        try (var connection = source.getConnection(); var statement = connection.createStatement();
                var result = statement.executeQuery("SELECT @@server_uuid, DATABASE(), CURRENT_USER()")) {
            if (!result.next()) throw new IllegalStateException("database identity unavailable");
            var server = result.getString(1); var schema = result.getString(2); var account = result.getString(3);
            if (blank(server) || blank(schema) || blank(account) || result.next())
                throw new IllegalStateException("database identity unavailable");
            return new Identity(server, schema, account);
        } catch (SQLException exception) {
            throw new IllegalStateException("unable to verify database identity", exception);
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT);
    }
}
