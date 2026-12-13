package com.yunect.devflow.app;

import com.yunect.devflow.security.api.TenantId;
import java.io.PrintStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import tools.jackson.databind.json.JsonMapper;

/** Offline copy of one tenant's project capacity data into empty migrated tables. */
final class LegacyCapacityTenantMigration {
    private record Table(String name,String from) {}
    private static final List<Table> TABLES=List.of(
        direct("capacity_project_plans"),
        child("capacity_project_plan_revisions","capacity_project_plans","p.id=c.plan_id"),
        direct("capacity_project_daily_snapshots"),
        child("capacity_project_daily_snapshot_members","capacity_project_daily_snapshots","p.id=c.snapshot_id"),
        direct("capacity_snapshot_policies"),
        child("capacity_snapshot_policy_history","capacity_snapshot_policies","p.scope_key=c.scope_key"),
        direct("capacity_snapshot_attempts"));
    record Result(String tenant,LegacyDeferredMigration.Identity source,LegacyDeferredMigration.Identity target,Map<String,Long> rows) {}
    private LegacyCapacityTenantMigration() {}
    private static Table direct(String table){return new Table(table,"FROM `"+table+"` c WHERE BINARY c.tenant_id=BINARY ?");}
    private static Table child(String table,String parent,String join){return new Table(table,"FROM `"+table+"` c JOIN `"+parent+"` p ON "+join+" WHERE BINARY p.tenant_id=BINARY ?");}

    static Result copy(DataSource source,DataSource target,String tenant,LegacyDeferredMigration.Identity expectedSource,LegacyDeferredMigration.Identity expectedTarget)throws SQLException {
        Objects.requireNonNull(source);Objects.requireNonNull(target);Objects.requireNonNull(expectedSource);Objects.requireNonNull(expectedTarget);new TenantId(tenant);
        try(Connection from=source.getConnection();Connection to=target.getConnection()){LegacyGlobalDataMigration.validateIdentity(from,to,expectedSource,expectedTarget);}
        Flyway.configure().dataSource(source).locations("classpath:db/migration/capacity").table("flyway_capacity_schema_history").load().validate();
        Flyway.configure().dataSource(target).locations("classpath:db/migration/capacity_tenant").table("flyway_capacity_tenant_history").load().validate();
        try(Connection from=source.getConnection();Connection to=target.getConnection()){
            LegacyGlobalDataMigration.validateIdentity(from,to,expectedSource,expectedTarget);
            LegacyDeferredMigration.requireInnoDB(from,"tenant_registry");
            var definitions=new LinkedHashMap<String,List<LegacyGlobalDataMigration.Column>>();
            for(Table table:TABLES){
                LegacyDeferredMigration.requireInnoDB(from,table.name());LegacyDeferredMigration.requireInnoDB(to,table.name());
                var columns=LegacyGlobalDataMigration.columns(from,table.name());
                if(columns.isEmpty()||!columns.equals(LegacyGlobalDataMigration.columns(to,table.name())))throw new IllegalStateException("source and destination columns differ: "+table.name());
                definitions.put(table.name(),columns);
            }
            from.setReadOnly(true);from.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);from.setAutoCommit(false);
            to.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);to.setAutoCommit(false);
            try{
                if(count(from,"SELECT COUNT(*) FROM tenant_registry WHERE BINARY tenant_id=BINARY ?",tenant)!=1)throw new IllegalArgumentException("source tenant not found");
                for(Table table:TABLES)if(LegacyGlobalDataMigration.count(to,table.name())!=0)throw new IllegalStateException("destination capacity tables must be empty");
                for(String sql:List.of(
                    "SELECT COUNT(*) FROM capacity_project_plan_revisions c LEFT JOIN capacity_project_plans p ON p.id=c.plan_id WHERE p.id IS NULL",
                    "SELECT COUNT(*) FROM capacity_project_daily_snapshot_members c LEFT JOIN capacity_project_daily_snapshots p ON p.id=c.snapshot_id WHERE p.id IS NULL",
                    "SELECT COUNT(*) FROM capacity_snapshot_policy_history c LEFT JOIN capacity_snapshot_policies p ON p.scope_key=c.scope_key WHERE p.scope_key IS NULL"))
                    if(count(from,sql,null)!=0)throw new IllegalStateException("source contains orphan capacity records");
                if(count(from,"SELECT COUNT(*) FROM capacity_snapshot_attempts a LEFT JOIN capacity_project_daily_snapshots s ON s.id=a.snapshot_id WHERE BINARY a.tenant_id=BINARY ? AND a.snapshot_id IS NOT NULL AND (s.id IS NULL OR BINARY s.tenant_id<>BINARY a.tenant_id OR BINARY s.project_id<>BINARY a.project_id)",tenant)!=0)throw new IllegalStateException("source contains invalid snapshot references");
                var copied=new LinkedHashMap<String,Long>();
                for(Table table:TABLES)copied.put(table.name(),LegacyGlobalDataMigration.copyTable(from,to,table.name(),definitions.get(table.name()),table.from(),tenant));
                for(Table table:TABLES)if(LegacyGlobalDataMigration.count(to,table.name())!=copied.get(table.name()))throw new IllegalStateException("destination counts changed during copy");
                from.rollback();to.commit();return new Result(tenant,expectedSource,expectedTarget,copied);
            }catch(SQLException|RuntimeException failure){
                try{to.rollback();}catch(SQLException rollback){failure.addSuppressed(rollback);}
                try{from.rollback();}catch(SQLException rollback){failure.addSuppressed(rollback);}
                throw failure;
            }
        }
    }
    private static long count(Connection connection,String sql,String tenant)throws SQLException {
        try(var stmt=connection.prepareStatement(sql)){if(tenant!=null)stmt.setString(1,tenant);try(var rows=stmt.executeQuery()){if(!rows.next())throw new SQLException("count unavailable");return rows.getLong(1);}}
    }
    static Result run(Map<String,String> env,PrintStream out)throws SQLException {
        var source=new LegacyDeferredMigration.Identity(LegacyDeferredMigration.required(env,"DEVFLOW_LEGACY_SOURCE_SERVER_UUID"),LegacyDeferredMigration.required(env,"DEVFLOW_LEGACY_SOURCE_DATABASE"));
        var target=new LegacyDeferredMigration.Identity(LegacyDeferredMigration.required(env,"DEVFLOW_SPLIT_TARGET_SERVER_UUID"),LegacyDeferredMigration.required(env,"DEVFLOW_SPLIT_TARGET_DATABASE"));
        var result=copy(LegacyDeferredMigration.dataSource(env,"DEVFLOW_LEGACY_SOURCE"),LegacyDeferredMigration.dataSource(env,"DEVFLOW_SPLIT_TARGET"),LegacyDeferredMigration.required(env,"DEVFLOW_SPLIT_TENANT"),source,target);
        Objects.requireNonNull(out).println(JsonMapper.builder().build().writeValueAsString(result));return result;
    }
}
