package com.yunect.devflow.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Produces a non-secret snapshot of observed database identities for offline backup. */
final class BackupResourceInventory {
    record Identity(String server, String database) {}
    record Entry(String name, String database, String tenant) {}
    record Inventory(String serverUuid, List<Entry> databases) {}
    private BackupResourceInventory() {}

    static List<Entry> inventory(Identity control, Map<TenantModuleDataSources.Key, Identity> sources, Set<String> tenants) {
        if (control == null || sources == null || tenants == null || sources.isEmpty()) throw new IllegalStateException("missing backup resources");
        check(control);
        var owners = new HashMap<String, String>();
        for (var entry : sources.entrySet()) {
            var identity = entry.getValue(); check(identity);
            if (!control.server().equals(identity.server())) throw new IllegalStateException("backup requires a single MySQL server");
            if (control.database().equalsIgnoreCase(identity.database())) throw new IllegalStateException("control and tenant databases must differ");
            var owner = entry.getKey().tenant().value();
            var previous = owners.putIfAbsent(identity.database(), owner);
            if (previous != null && !previous.equals(owner)) throw new IllegalStateException("database assigned to multiple tenants");
        }
        if (!Set.copyOf(owners.values()).equals(tenants)) throw new IllegalStateException("configured resources do not cover registered tenants");
        if (owners.keySet().stream().map(value -> value.toLowerCase(java.util.Locale.ROOT)).distinct().count() != owners.size())
            throw new IllegalStateException("case-ambiguous database names are not supported");
        var result = new ArrayList<Entry>();
        result.add(new Entry("control", control.database(), null));
        owners.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> result.add(new Entry(name(e.getValue(), e.getKey()), e.getKey(), e.getValue())));
        if (result.size() > 128 || result.stream().map(Entry::name).distinct().count() != result.size()) throw new IllegalStateException("invalid backup inventory size or name collision");
        return List.copyOf(result);
    }

    static void run(Environment env) throws Exception {
        if (!"tenant-module".equals(env.getProperty("devflow.data-isolation.mode"))) throw new IllegalStateException("backup inventory requires tenant-module mode");
        var path = env.getProperty("devflow.backup.inventory-path");
        if (path == null || path.isBlank()) throw new IllegalArgumentException("devflow.backup.inventory-path is required");
        var control = LocalCommandDataSource.from(env);
        try (var pools = TenantModuleResourcePools.open(env)) {
            var sources = pools.sources().resourcesForMigration();
            MySqlTenantResourceValidator.validateControl(control, sources);
            TenantResourceCoverage.validate(control, sources.keySet(), env);
            var identities = new HashMap<TenantModuleDataSources.Key, Identity>();
            for (var entry : sources.entrySet()) identities.put(entry.getKey(), identify(entry.getValue()));
            var tenants = Set.copyOf(new JdbcTemplate(control).queryForList("SELECT tenant_id FROM tenant_registry", String.class));
            var controlIdentity = identify(control);
            var entries = inventory(controlIdentity, identities, tenants);
            var json = JsonMapper.builder().build().writeValueAsBytes(new Inventory(controlIdentity.server(), entries));
            Files.write(Path.of(path), json, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        }
    }

    private static Identity identify(DataSource source) {
        return new JdbcTemplate(source).queryForObject("SELECT @@server_uuid, DATABASE()", (row, n) -> new Identity(row.getString(1), row.getString(2)));
    }
    private static void check(Identity identity) {
        if (identity == null || identity.server() == null || identity.server().isBlank() || identity.database() == null || !identity.database().matches("[A-Za-z0-9_]{1,64}")) throw new IllegalStateException("invalid database identity");
    }
    private static String name(String tenant, String database) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest((tenant + "\0" + database).getBytes(StandardCharsets.UTF_8));
            return "db_" + HexFormat.of().formatHex(digest, 0, 16);
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
