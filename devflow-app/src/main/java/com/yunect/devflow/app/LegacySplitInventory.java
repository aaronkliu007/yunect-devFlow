package com.yunect.devflow.app;

import java.io.PrintStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import tools.jackson.databind.json.JsonMapper;

/** Read-only inventory of the current shared personal and capacity schemas. */
final class LegacySplitInventory {
    private static final String[] GLOBAL = {
        "workbench_preferences", "workbench_preference_events", "personal_recent_owners",
        "personal_recent_projects", "personal_order_heads", "personal_order_items", "personal_order_events",
        "personal_view_heads", "personal_views", "personal_view_events", "capacity_owners", "capacity_personal_revisions"
    };
    private static final String[] TENANT_SOURCE = {
        "personal_deferred_owners", "personal_deferred_work", "personal_deferred_events",
        "capacity_project_plans", "capacity_project_plan_revisions", "capacity_project_daily_snapshots",
        "capacity_project_daily_snapshot_members", "capacity_snapshot_policies", "capacity_snapshot_policy_history", "capacity_snapshot_attempts"
    };
    private static final String[][] TENANT = {
        {"deferred_work", "SELECT tenant_id,COUNT(*) FROM personal_deferred_work GROUP BY BINARY tenant_id,tenant_id"},
        {"deferred_events", "SELECT tenant_id,COUNT(*) FROM personal_deferred_events GROUP BY BINARY tenant_id,tenant_id"},
        {"deferred_owners", "SELECT tenant_id,COUNT(DISTINCT owner_id) FROM (SELECT tenant_id,owner_id FROM personal_deferred_work UNION SELECT tenant_id,owner_id FROM personal_deferred_events) owners GROUP BY BINARY tenant_id,tenant_id"},
        {"capacity_plans", "SELECT tenant_id,COUNT(*) FROM capacity_project_plans GROUP BY BINARY tenant_id,tenant_id"},
        {"capacity_plan_revisions", "SELECT p.tenant_id,COUNT(*) FROM capacity_project_plan_revisions r JOIN capacity_project_plans p ON p.id=r.plan_id GROUP BY BINARY p.tenant_id,p.tenant_id"},
        {"capacity_snapshots", "SELECT tenant_id,COUNT(*) FROM capacity_project_daily_snapshots GROUP BY BINARY tenant_id,tenant_id"},
        {"capacity_snapshot_members", "SELECT p.tenant_id,COUNT(*) FROM capacity_project_daily_snapshot_members r JOIN capacity_project_daily_snapshots p ON p.id=r.snapshot_id GROUP BY BINARY p.tenant_id,p.tenant_id"},
        {"capacity_policies", "SELECT tenant_id,COUNT(*) FROM capacity_snapshot_policies GROUP BY BINARY tenant_id,tenant_id"},
        {"capacity_policy_history", "SELECT p.tenant_id,COUNT(*) FROM capacity_snapshot_policy_history r JOIN capacity_snapshot_policies p ON p.scope_key=r.scope_key GROUP BY BINARY p.tenant_id,p.tenant_id"},
        {"capacity_attempts", "SELECT tenant_id,COUNT(*) FROM capacity_snapshot_attempts GROUP BY BINARY tenant_id,tenant_id"}
    };
    record Inventory(String serverUuid, String sourceDatabase, Map<String,Long> global, Map<String,Long> tenantSource,
                     Map<String,Map<String,Long>> tenants, Map<String,Long> unassigned,
                     String warning) {}
    private LegacySplitInventory() {}

    static Inventory inspect(DataSource source) throws SQLException {
        Objects.requireNonNull(source);
        validate(source,"personal","flyway_personal_schema_history");
        validate(source,"capacity","flyway_capacity_schema_history");
        try (Connection connection=source.getConnection()) {
            connection.setReadOnly(true);
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            connection.setAutoCommit(false);
            try {
                String server,db;
                try(var statement=connection.createStatement();var result=statement.executeQuery("SELECT @@server_uuid,DATABASE()")){
                    if(!result.next())throw new SQLException("database identity unavailable");
                    server=result.getString(1);db=result.getString(2);
                    if(server==null||server.isBlank()||db==null||db.isBlank())throw new SQLException("database identity unavailable");
                }
                var global=new LinkedHashMap<String,Long>();
                for(String table:GLOBAL)global.put(table,count(connection,"SELECT COUNT(*) FROM `"+table+"`"));
                var tenantSource=new LinkedHashMap<String,Long>();
                for(String table:TENANT_SOURCE)tenantSource.put(table,count(connection,"SELECT COUNT(*) FROM `"+table+"`"));
                var tenants=new TreeMap<String,Map<String,Long>>();
                for(var query:TENANT){
                    try(var statement=connection.createStatement();var result=statement.executeQuery(query[1])){
                        while(result.next()){
                            String tenant=result.getString(1);if(tenant==null||tenant.isBlank())throw new SQLException("invalid tenant identifier");
                            tenants.computeIfAbsent(tenant,key->new LinkedHashMap<>()).put(query[0],result.getLong(2));
                        }
                    }
                }
                var unassigned=new LinkedHashMap<String,Long>();
                unassigned.put("deferred_owners_without_events_or_work",count(connection,"SELECT COUNT(*) FROM personal_deferred_owners o WHERE NOT EXISTS (SELECT 1 FROM personal_deferred_work w WHERE w.owner_id=o.id) AND NOT EXISTS (SELECT 1 FROM personal_deferred_events e WHERE e.owner_id=o.id)"));
                unassigned.put("orphan_deferred_work",count(connection,"SELECT COUNT(*) FROM personal_deferred_work w LEFT JOIN personal_deferred_owners o ON o.id=w.owner_id WHERE o.id IS NULL"));
                unassigned.put("orphan_deferred_events",count(connection,"SELECT COUNT(*) FROM personal_deferred_events e LEFT JOIN personal_deferred_owners o ON o.id=e.owner_id WHERE o.id IS NULL"));
                unassigned.put("snapshot_attempts_with_missing_or_foreign_snapshot",count(connection,"SELECT COUNT(*) FROM capacity_snapshot_attempts a LEFT JOIN capacity_project_daily_snapshots s ON s.id=a.snapshot_id WHERE a.snapshot_id IS NOT NULL AND (s.id IS NULL OR BINARY s.tenant_id<>BINARY a.tenant_id OR BINARY s.project_id<>BINARY a.project_id)"));
                unassigned.put("orphan_plan_revisions",count(connection,"SELECT COUNT(*) FROM capacity_project_plan_revisions r LEFT JOIN capacity_project_plans p ON p.id=r.plan_id WHERE p.id IS NULL"));
                unassigned.put("orphan_snapshot_members",count(connection,"SELECT COUNT(*) FROM capacity_project_daily_snapshot_members r LEFT JOIN capacity_project_daily_snapshots p ON p.id=r.snapshot_id WHERE p.id IS NULL"));
                unassigned.put("orphan_policy_history",count(connection,"SELECT COUNT(*) FROM capacity_snapshot_policy_history r LEFT JOIN capacity_snapshot_policies p ON p.scope_key=r.scope_key WHERE p.scope_key IS NULL"));
                for(var entry:tenants.entrySet()){
                    try(var statement=connection.prepareStatement("SELECT COUNT(*) FROM tenant_registry WHERE BINARY tenant_id=BINARY ?")){
                        statement.setString(1,entry.getKey());try(var result=statement.executeQuery()){result.next();if(result.getLong(1)!=1)unassigned.put("unregistered_tenant:"+entry.getKey(),1L);}
                    }
                }
                connection.rollback();
                return new Inventory(server,db,global,tenantSource,tenants,unassigned,"Read-only inventory only; not a migration, backup, consistency guarantee, or readiness check. Stop writes and re-run before migration.");
            }catch(SQLException|RuntimeException failure){connection.rollback();throw failure;}
        }
    }
    private static long count(Connection connection,String sql)throws SQLException {
        try(var statement=connection.createStatement();var result=statement.executeQuery(sql)){if(!result.next())throw new SQLException("count unavailable");return result.getLong(1);}
    }
    private static void validate(DataSource source,String module,String history){
        Flyway.configure().dataSource(source).locations("classpath:db/migration/"+module).table(history).load().validate();
    }
    static void run(DataSource source,PrintStream out)throws SQLException {
        Objects.requireNonNull(out).println(JsonMapper.builder().build().writeValueAsString(inspect(source)));
    }
}
