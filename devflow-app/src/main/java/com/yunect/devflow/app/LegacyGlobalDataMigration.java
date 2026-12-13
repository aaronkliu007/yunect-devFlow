package com.yunect.devflow.app;

import java.io.PrintStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import tools.jackson.databind.json.JsonMapper;

/** Copies cross-tenant data into empty migrated control tables. */
final class LegacyGlobalDataMigration {
    enum Kind {
        PERSONAL("personal","flyway_personal_schema_history","personal_global","flyway_personal_global_history",
                List.of("workbench_preferences","workbench_preference_events","personal_recent_owners","personal_recent_projects","personal_order_heads","personal_order_items","personal_order_events","personal_view_heads","personal_views","personal_view_events")),
        CAPACITY("capacity","flyway_capacity_schema_history","capacity_global","flyway_capacity_global_history",
                List.of("capacity_owners","capacity_personal_revisions"));
        final String sourceLocation,sourceHistory,targetLocation,targetHistory;final List<String> tables;
        Kind(String sourceLocation,String sourceHistory,String targetLocation,String targetHistory,List<String> tables){this.sourceLocation=sourceLocation;this.sourceHistory=sourceHistory;this.targetLocation=targetLocation;this.targetHistory=targetHistory;this.tables=tables;}
    }
    record Column(String name,String type,String nullable,String charset,String collation,String extra) {}
    record Result(LegacyDeferredMigration.Identity source,LegacyDeferredMigration.Identity target,Map<String,Long> rows) {}
    private LegacyGlobalDataMigration() {}

    static Result copy(DataSource source,DataSource target,LegacyDeferredMigration.Identity expectedSource,LegacyDeferredMigration.Identity expectedTarget)throws SQLException {
        return copy(source,target,expectedSource,expectedTarget,Kind.PERSONAL);
    }
    static Result copy(DataSource source,DataSource target,LegacyDeferredMigration.Identity expectedSource,LegacyDeferredMigration.Identity expectedTarget,Kind kind)throws SQLException {
        Objects.requireNonNull(kind);Objects.requireNonNull(source);Objects.requireNonNull(target);Objects.requireNonNull(expectedSource);Objects.requireNonNull(expectedTarget);
        try(Connection from=source.getConnection();Connection to=target.getConnection()) { validateIdentity(from,to,expectedSource,expectedTarget); }
        Flyway.configure().dataSource(source).locations("classpath:db/migration/"+kind.sourceLocation).table(kind.sourceHistory).load().validate();
        Flyway.configure().dataSource(target).locations("classpath:db/migration/"+kind.targetLocation).table(kind.targetHistory).load().validate();
        try(Connection from=source.getConnection();Connection to=target.getConnection()) {
            validateIdentity(from,to,expectedSource,expectedTarget);
            var definitions=new LinkedHashMap<String,List<Column>>();
            for(String table:kind.tables){
                LegacyDeferredMigration.requireInnoDB(from,table);LegacyDeferredMigration.requireInnoDB(to,table);
                var before=columns(from,table);var after=columns(to,table);
                if(before.isEmpty() || !before.equals(after))throw new IllegalStateException("source and destination columns differ: "+table);
                definitions.put(table,before);
            }
            from.setReadOnly(true);from.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);from.setAutoCommit(false);
            to.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);to.setAutoCommit(false);
            try{
                for(String table:kind.tables)if(count(to,table)!=0)throw new IllegalStateException("destination selected tables must be empty");
                var copied=new LinkedHashMap<String,Long>();
                for(String table:kind.tables)copied.put(table,copyTable(from,to,table,definitions.get(table)));
                for(String table:kind.tables)if(count(to,table)!=copied.get(table))throw new IllegalStateException("destination counts changed during copy");
                from.rollback();to.commit();return new Result(expectedSource,expectedTarget,copied);
            }catch(SQLException|RuntimeException failure){
                try{to.rollback();}catch(SQLException rollback){failure.addSuppressed(rollback);}
                try{from.rollback();}catch(SQLException rollback){failure.addSuppressed(rollback);}
                throw failure;
            }
        }
    }
    static void validateIdentity(Connection from,Connection to,LegacyDeferredMigration.Identity expectedSource,LegacyDeferredMigration.Identity expectedTarget)throws SQLException {
        var source=LegacyDeferredMigration.identity(from);var target=LegacyDeferredMigration.identity(to);
        if(!source.equals(expectedSource)||!target.equals(expectedTarget))throw new IllegalArgumentException("source or destination does not match expected identity");
        if(source.server().equalsIgnoreCase(target.server())&&source.database().equalsIgnoreCase(target.database()))throw new IllegalArgumentException("source and destination must be distinct databases");
    }
    static List<Column> columns(Connection connection,String table)throws SQLException {
        var result=new ArrayList<Column>();
        try(var stmt=connection.prepareStatement("SELECT COLUMN_NAME,COLUMN_TYPE,IS_NULLABLE,CHARACTER_SET_NAME,COLLATION_NAME,EXTRA FROM information_schema.columns WHERE table_schema=DATABASE() AND BINARY table_name=BINARY ? ORDER BY ORDINAL_POSITION")){
            stmt.setString(1,table);try(var rows=stmt.executeQuery()){while(rows.next()){
                String name=rows.getString(1);if(name==null||!name.matches("[A-Za-z_][A-Za-z0-9_]*"))throw new IllegalStateException("unsupported column name");
                result.add(new Column(name,rows.getString(2),rows.getString(3),rows.getString(4),rows.getString(5),rows.getString(6)));
            }}
        }return List.copyOf(result);
    }
    static long count(Connection connection,String table)throws SQLException {
        try(var stmt=connection.createStatement();var rows=stmt.executeQuery("SELECT COUNT(*) FROM `"+table+"`")){if(!rows.next())throw new SQLException("count unavailable");return rows.getLong(1);}
    }
    private static long copyTable(Connection from,Connection to,String table,List<Column> columns)throws SQLException {
        return copyTable(from,to,table,columns,"FROM `"+table+"` c",null);
    }
    static long copyTable(Connection from,Connection to,String table,List<Column> columns,String fromClause,String tenant)throws SQLException {
        String names=String.join(",",columns.stream().map(c->"`"+c.name()+"`").toList());
        String selected=String.join(",",columns.stream().map(c->"c.`"+c.name()+"`").toList());
        String values=String.join(",",java.util.Collections.nCopies(columns.size(),"?"));
        try(var query=from.prepareStatement("SELECT "+selected+" "+fromClause);var insert=to.prepareStatement("INSERT INTO `"+table+"` ("+names+") VALUES ("+values+")")){
            if(tenant!=null)query.setString(1,tenant);
            query.setFetchSize(Integer.MIN_VALUE);long count=0;
            try(var rows=query.executeQuery()){
                var metadata=rows.getMetaData();
                while(rows.next()){
                    for(int i=1;i<=columns.size();i++){
                        int type=metadata.getColumnType(i);Object value=switch(type){case Types.TIMESTAMP->rows.getObject(i,LocalDateTime.class);case Types.DATE->rows.getObject(i,LocalDate.class);default->rows.getObject(i);};
                        if(value==null)insert.setNull(i,type);else insert.setObject(i,value);
                    }
                    insert.addBatch();if(++count%100==0)insert.executeBatch();
                }
            }insert.executeBatch();return count;
        }
    }
    static Result run(Map<String,String> env,PrintStream out)throws SQLException {return run(env,out,Kind.PERSONAL);}
    static Result run(Map<String,String> env,PrintStream out,Kind kind)throws SQLException {
        Objects.requireNonNull(out);Objects.requireNonNull(kind);
        var expectedSource=new LegacyDeferredMigration.Identity(LegacyDeferredMigration.required(env,"DEVFLOW_LEGACY_SOURCE_SERVER_UUID"),LegacyDeferredMigration.required(env,"DEVFLOW_LEGACY_SOURCE_DATABASE"));
        var expectedTarget=new LegacyDeferredMigration.Identity(LegacyDeferredMigration.required(env,"DEVFLOW_SPLIT_TARGET_SERVER_UUID"),LegacyDeferredMigration.required(env,"DEVFLOW_SPLIT_TARGET_DATABASE"));
        var result=copy(LegacyDeferredMigration.dataSource(env,"DEVFLOW_LEGACY_SOURCE"),LegacyDeferredMigration.dataSource(env,"DEVFLOW_SPLIT_TARGET"),expectedSource,expectedTarget,kind);
        out.println(JsonMapper.builder().build().writeValueAsString(result));return result;
    }
}
