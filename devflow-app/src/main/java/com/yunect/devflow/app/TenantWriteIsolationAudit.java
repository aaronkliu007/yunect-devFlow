package com.yunect.devflow.app;

import java.io.PrintStream;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

/** Uses EXPLAIN only; this checks observed objects, not all database grants. */
final class TenantWriteIsolationAudit {
 private record Table(String name,List<String> columns) {}
 private record Resource(String label,DataSource source,String server,String schema,List<Table> tables) {}
 private TenantWriteIsolationAudit() {}

 static void run(Environment environment,PrintStream output) {
  if(!"tenant-module".equals(environment.getProperty("devflow.data-isolation.mode")))throw new IllegalArgumentException("write audit requires tenant-module data isolation");
  var control=LocalCommandDataSource.from(environment);
  var count=new JdbcTemplate(control).queryForObject("SELECT COUNT(*) FROM tenant_registry WHERE status='ACTIVE'",Integer.class);
  if(count==null || count==0)throw new IllegalStateException("no active tenant is available for write isolation audit");
  try(var pools=TenantModuleResourcePools.open(environment)){
   var resources=pools.sources().resourcesForMigration();
   TenantResourceCoverage.validate(control,resources.keySet(),environment);
   audit(control,resources,output);
  }
 }

 static void audit(DataSource control,Map<TenantModuleDataSources.Key,? extends DataSource> sources,PrintStream output) {
  Objects.requireNonNull(control);Objects.requireNonNull(sources);Objects.requireNonNull(output);
  MySqlTenantResourceValidator.validate(sources);MySqlTenantResourceValidator.validateControl(control,sources);
  var resources=new ArrayList<Resource>();resources.add(describe("control",control));
  sources.entrySet().stream().sorted(Comparator.comparing((Map.Entry<TenantModuleDataSources.Key,? extends DataSource> e)->e.getKey().tenant().value()).thenComparing(e->e.getKey().module())).forEach(e->resources.add(describe("tenant="+e.getKey().tenant().value()+" module="+e.getKey().module(),e.getValue())));
  int attempts=0,skipped=0;
  for(var reader:resources)for(var target:resources){
   if(reader==target)continue;if(!reader.server().equals(target.server())){skipped++;continue;}
   try(var connection=reader.source().getConnection();var statement=connection.createStatement()){
    var candidates=new java.util.LinkedHashMap<String,java.util.LinkedHashSet<String>>();
    for(var table:target.tables())candidates.computeIfAbsent(table.name(),ignored->new java.util.LinkedHashSet<>()).addAll(table.columns());
    // In separate schemas, the reader may have grants on a table hidden from its nominal owner.
    // In a shared schema, reader-visible tables may belong to the reader itself.
    if(!reader.schema().equals(target.schema()))for(var table:visibleTables(connection,target.schema()))
     candidates.computeIfAbsent(table.name(),ignored->new java.util.LinkedHashSet<>()).addAll(table.columns());
    for(var entry:candidates.entrySet()){
     var table=new Table(entry.getKey(),List.copyOf(entry.getValue()));
     String full=quote(target.schema())+"."+quote(table.name());
     check(statement,"EXPLAIN DELETE FROM "+full+" WHERE 1=0",reader,target,table,"DELETE");attempts++;
     if(table.columns().isEmpty())throw new IllegalStateException("no visible writable columns to audit: reader="+reader.label()+" target="+target.label()+" table="+table.name());
     for(var column:table.columns()){
      check(statement,"EXPLAIN INSERT INTO "+full+" ("+quote(column)+") VALUES (NULL)",reader,target,table,"INSERT column="+column);attempts++;
      check(statement,"EXPLAIN UPDATE "+full+" SET "+quote(column)+"=NULL WHERE 1=0",reader,target,table,"UPDATE column="+column);attempts++;
     }
    }
   }catch(SQLException failure){throw new IllegalStateException("write audit connection unavailable: "+reader.label(),failure);}
  }
  if(attempts==0)throw new IllegalStateException("no comparable resource pairs on the same MySQL server");
  output.println("Write isolation audit passed: denied EXPLAIN probes="+attempts+", cross-server resource pairs not tested="+skipped+". Target-visible objects and, across different schemas, reader-visible objects were checked; shared-schema ownership, hidden objects, routines, topology and all grants are not verified.");
 }
 private static List<Table> visibleTables(java.sql.Connection connection,String schema)throws SQLException {
  var names=new ArrayList<String>();
  try(var query=connection.prepareStatement("SELECT t.table_name FROM information_schema.tables t LEFT JOIN information_schema.views v ON v.table_schema=t.table_schema AND v.table_name=t.table_name WHERE t.table_schema=? AND (t.table_type='BASE TABLE' OR (t.table_type='VIEW' AND v.is_updatable='YES')) ORDER BY t.table_name")) {
   query.setString(1,schema);try(var rows=query.executeQuery()){while(rows.next())names.add(rows.getString(1));}
  }
  var tables=new ArrayList<Table>();
  try(var query=connection.prepareStatement("SELECT column_name FROM information_schema.columns WHERE table_schema=? AND table_name=? AND extra NOT LIKE '%VIRTUAL GENERATED%' AND extra NOT LIKE '%STORED GENERATED%' ORDER BY ordinal_position")) {
   for(var name:names){query.setString(1,schema);query.setString(2,name);var columns=new ArrayList<String>();try(var rows=query.executeQuery()){while(rows.next())columns.add(rows.getString(1));}tables.add(new Table(name,List.copyOf(columns)));}
  }
  return tables;
 }
 private static void check(java.sql.Statement statement,String sql,Resource reader,Resource target,Table table,String operation){
  try(var ignored=statement.executeQuery(sql)){throw new IllegalStateException("cross-resource write allowed: reader="+reader.label()+" target="+target.label()+" table="+table.name()+" operation="+operation);}
  catch(SQLException failure){if(failure.getErrorCode()!=1044 && failure.getErrorCode()!=1142 && failure.getErrorCode()!=1143)throw new IllegalStateException("write audit could not determine access: reader="+reader.label()+" target="+target.label()+" table="+table.name()+" operation="+operation,failure);}
 }
 private static Resource describe(String label,DataSource source){
  try(var connection=source.getConnection();var statement=connection.createStatement()){
   String server,schema;try(var result=statement.executeQuery("SELECT @@server_uuid, DATABASE()")){if(!result.next())throw new IllegalStateException("database identity unavailable: "+label);server=result.getString(1);schema=result.getString(2);if(server==null||schema==null)throw new IllegalStateException("database identity unavailable: "+label);}
   var names=new ArrayList<String>();try(var result=statement.executeQuery("SELECT t.table_name FROM information_schema.tables t LEFT JOIN information_schema.views v ON v.table_schema=t.table_schema AND v.table_name=t.table_name WHERE t.table_schema=DATABASE() AND (t.table_type='BASE TABLE' OR (t.table_type='VIEW' AND v.is_updatable='YES')) ORDER BY t.table_name")){while(result.next())names.add(result.getString(1));}
   if(names.isEmpty())throw new IllegalStateException("no visible base tables or updatable views to audit: "+label);
   var tables=new ArrayList<Table>();try(var query=connection.prepareStatement("SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=? AND extra NOT LIKE '%VIRTUAL GENERATED%' AND extra NOT LIKE '%STORED GENERATED%' ORDER BY ordinal_position")){
    for(var name:names){query.setString(1,name);var columns=new ArrayList<String>();try(var result=query.executeQuery()){while(result.next())columns.add(result.getString(1));}if(columns.isEmpty())throw new IllegalStateException("no visible writable columns to audit: "+label+" table="+name);tables.add(new Table(name,List.copyOf(columns)));}
   }
   return new Resource(label,source,server,schema,List.copyOf(tables));
  }catch(SQLException failure){throw new IllegalStateException("unable to inspect base tables: "+label,failure);}
 }
 private static String quote(String identifier){return "`"+identifier.replace("`","``")+"`";}
}
