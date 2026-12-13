package com.yunect.devflow.app;

import com.yunect.devflow.security.api.TenantId;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Objects;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.json.JsonMapper;

/** Copies one tenant's deferred-work data into an empty, already migrated destination. */
final class LegacyDeferredMigration {
    record Identity(String server,String database) {}
    record Result(String tenant,Identity source,Identity target,long owners,long work,long events) {}
    private LegacyDeferredMigration() {}

    static Result copy(DataSource source,DataSource target,String tenant,Identity expectedSource,Identity expectedTarget) throws SQLException {
        Objects.requireNonNull(source);Objects.requireNonNull(target);Objects.requireNonNull(expectedSource);Objects.requireNonNull(expectedTarget);new TenantId(tenant);
        try(Connection from=source.getConnection();Connection to=target.getConnection()) {
            var actualSource=identity(from);var actualTarget=identity(to);
            if(!actualSource.equals(expectedSource) || !actualTarget.equals(expectedTarget))throw new IllegalArgumentException("source or destination does not match expected identity");
            if(actualSource.server().equalsIgnoreCase(actualTarget.server()) && actualSource.database().equalsIgnoreCase(actualTarget.database()))throw new IllegalArgumentException("source and destination must be distinct databases");
        }
        Flyway.configure().dataSource(source).locations("classpath:db/migration/personal").table("flyway_personal_schema_history").load().validate();
        Flyway.configure().dataSource(target).locations("classpath:db/migration/personal_tenant").table("flyway_personal_tenant_history").load().validate();
        try(Connection from=source.getConnection();Connection to=target.getConnection()) {
            Identity src=identity(from),dst=identity(to);
            if(!src.equals(expectedSource) || !dst.equals(expectedTarget))throw new IllegalStateException("database identity changed during validation");
            for(String table:new String[]{"tenant_registry","personal_deferred_owners","personal_deferred_work","personal_deferred_events"})requireInnoDB(from,table);
            for(String table:new String[]{"personal_deferred_owners","personal_deferred_work","personal_deferred_events"})requireInnoDB(to,table);
            from.setReadOnly(true);from.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);from.setAutoCommit(false);
            to.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);to.setAutoCommit(false);
            try {
                if(single(from,"SELECT COUNT(*) FROM tenant_registry WHERE BINARY tenant_id=BINARY ?",tenant)!=1)throw new IllegalArgumentException("source tenant not found");
                for(String table:new String[]{"personal_deferred_owners","personal_deferred_work","personal_deferred_events"})
                    if(single(to,"SELECT COUNT(*) FROM `"+table+"`",null)!=0)throw new IllegalStateException("destination deferred tables must be empty");
                for(String table:new String[]{"personal_deferred_work","personal_deferred_events"})
                    if(single(from,"SELECT COUNT(*) FROM "+table+" v LEFT JOIN personal_deferred_owners o ON o.id=v.owner_id WHERE BINARY v.tenant_id=BINARY ? AND o.id IS NULL",tenant)!=0)throw new IllegalStateException("source contains orphan deferred records");
                long owners=copyOwners(from,to,tenant),work=copyRows(from,to,tenant,false),events=copyRows(from,to,tenant,true);
                if(single(to,"SELECT COUNT(*) FROM personal_deferred_owners",null)!=owners || single(to,"SELECT COUNT(*) FROM personal_deferred_work",null)!=work || single(to,"SELECT COUNT(*) FROM personal_deferred_events",null)!=events)throw new IllegalStateException("destination counts changed during copy");
                from.rollback();to.commit();return new Result(tenant,src,dst,owners,work,events);
            } catch(SQLException|RuntimeException failure) {
                try{to.rollback();}catch(SQLException rollback){failure.addSuppressed(rollback);}
                try{from.rollback();}catch(SQLException rollback){failure.addSuppressed(rollback);}
                throw failure;
            }
        }
    }
    private static long copyOwners(Connection from,Connection to,String tenant)throws SQLException {
        String sql="SELECT o.id,o.issuer,o.subject_id FROM personal_deferred_owners o WHERE EXISTS (SELECT 1 FROM personal_deferred_work w WHERE w.owner_id=o.id AND BINARY w.tenant_id=BINARY ?) OR EXISTS (SELECT 1 FROM personal_deferred_events e WHERE e.owner_id=o.id AND BINARY e.tenant_id=BINARY ?) ORDER BY o.id";
        try(var query=from.prepareStatement(sql);var insert=to.prepareStatement("INSERT INTO personal_deferred_owners (id,issuer,subject_id) VALUES (?,?,?)")){
            query.setString(1,tenant);query.setString(2,tenant);query.setFetchSize(Integer.MIN_VALUE);long count=0;
            try(ResultSet rows=query.executeQuery()){while(rows.next()){insert.setLong(1,rows.getLong(1));insert.setString(2,rows.getString(2));insert.setString(3,rows.getString(3));insert.addBatch();if(++count%100==0)insert.executeBatch();}}
            insert.executeBatch();return count;
        }
    }
    private static long copyRows(Connection from,Connection to,String tenant,boolean event)throws SQLException {
        String table=event?"personal_deferred_events":"personal_deferred_work";
        String columns=event?"request_id,owner_id,tenant_id,project_id,item_id,deferred,created_at,resume_on":"owner_id,tenant_id,project_id,item_id,created_at,resume_on";
        String values=event?"?,?,?,?,?,?,?,?":"?,?,?,?,?,?";
        try(var query=from.prepareStatement("SELECT "+columns+" FROM "+table+" WHERE BINARY tenant_id=BINARY ?");var insert=to.prepareStatement("INSERT INTO "+table+" ("+columns+") VALUES ("+values+")")){
            query.setString(1,tenant);query.setFetchSize(Integer.MIN_VALUE);long count=0;
            try(ResultSet rows=query.executeQuery()){while(rows.next()){
                int i=1;if(event)insert.setString(i,rows.getString(i++));
                insert.setLong(i,rows.getLong(i++));insert.setString(i,rows.getString(i++));insert.setString(i,rows.getString(i++));insert.setString(i,rows.getString(i++));
                if(event)insert.setBoolean(i,rows.getBoolean(i++));
                insert.setObject(i,rows.getObject(i++,LocalDateTime.class));insert.setObject(i,rows.getObject(i,LocalDate.class));
                insert.addBatch();if(++count%100==0)insert.executeBatch();
            }}insert.executeBatch();return count;
        }
    }
    static void requireInnoDB(Connection connection,String table)throws SQLException {
        try(var stmt=connection.prepareStatement("SELECT TABLE_TYPE,ENGINE FROM information_schema.tables WHERE table_schema=DATABASE() AND BINARY table_name=BINARY ?")){
            stmt.setString(1,table);try(var rows=stmt.executeQuery()){
                if(!rows.next() || !"BASE TABLE".equals(rows.getString(1)) || !"InnoDB".equalsIgnoreCase(rows.getString(2)) || rows.next())throw new IllegalStateException("expected InnoDB table: "+table);
            }
        }
    }
    private static long single(Connection connection,String sql,String argument)throws SQLException {
        try(var stmt=connection.prepareStatement(sql)){if(argument!=null)stmt.setString(1,argument);try(var rows=stmt.executeQuery()){if(!rows.next())throw new SQLException("count unavailable");return rows.getLong(1);}}
    }
    static Identity identity(Connection connection)throws SQLException {
        try(var stmt=connection.createStatement();var rows=stmt.executeQuery("SELECT @@server_uuid,DATABASE()")){if(!rows.next())throw new SQLException("database identity unavailable");String server=rows.getString(1),db=rows.getString(2);if(server==null||server.isBlank()||db==null||db.isBlank())throw new SQLException("database identity unavailable");return new Identity(server,db);}
    }
    static String required(Map<String,String> env,String key){String value=env.get(key);if(value==null||value.isBlank())throw new IllegalArgumentException(key+" is required");return value;}
    static DataSource dataSource(Map<String,String> env,String prefix){
        String url=required(env,prefix+"_URL");if(!url.startsWith("jdbc:mysql://"))throw new IllegalArgumentException("MySQL JDBC URL required");
        var uri=java.net.URI.create(url.substring(5));if(uri.getUserInfo()!=null)throw new IllegalArgumentException("credentials must not appear in JDBC URL");
        if(uri.getRawQuery()!=null)for(String part:uri.getRawQuery().split("&")){String key=java.net.URLDecoder.decode(part.split("=",2)[0],java.nio.charset.StandardCharsets.UTF_8);if(key.equalsIgnoreCase("user")||key.toLowerCase(java.util.Locale.ROOT).contains("password")||key.toLowerCase(java.util.Locale.ROOT).contains("secret")||key.toLowerCase(java.util.Locale.ROOT).contains("token"))throw new IllegalArgumentException("credentials must not appear in JDBC URL");}
        return new DriverManagerDataSource(url,required(env,prefix+"_USERNAME"),required(env,prefix+"_PASSWORD"));
    }
    static Result run(Map<String,String> env,java.io.PrintStream out)throws SQLException {
        Objects.requireNonNull(out);
        var expectedSource=new Identity(required(env,"DEVFLOW_LEGACY_SOURCE_SERVER_UUID"),required(env,"DEVFLOW_LEGACY_SOURCE_DATABASE"));
        var expectedTarget=new Identity(required(env,"DEVFLOW_SPLIT_TARGET_SERVER_UUID"),required(env,"DEVFLOW_SPLIT_TARGET_DATABASE"));
        var result=copy(dataSource(env,"DEVFLOW_LEGACY_SOURCE"),dataSource(env,"DEVFLOW_SPLIT_TARGET"),required(env,"DEVFLOW_SPLIT_TENANT"),expectedSource,expectedTarget);
        out.println(JsonMapper.builder().build().writeValueAsString(result));
        return result;
    }
}
