package com.yunect.devflow.app;

import java.io.PrintStream;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.core.env.Environment;

/** Read-only sampling of tables and views visible to each configured account, not a grant audit. */
final class TenantReadIsolationAudit {
 private record Resource(String label,DataSource source,String server,String schema,List<String> tables) {}
 private TenantReadIsolationAudit() {}
 static void run(Environment environment,PrintStream output) {
  if(!"tenant-module".equals(environment.getProperty("devflow.data-isolation.mode")))throw new IllegalArgumentException("read audit requires tenant-module data isolation");
  var control=LocalCommandDataSource.from(environment);
  var count=new org.springframework.jdbc.core.JdbcTemplate(control).queryForObject("SELECT COUNT(*) FROM tenant_registry WHERE status='ACTIVE'",Integer.class);
  if(count==null || count==0)throw new IllegalStateException("no active tenant is available for read isolation audit");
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
  sources.entrySet().stream().sorted(java.util.Comparator.comparing((Map.Entry<TenantModuleDataSources.Key,? extends DataSource> entry)->entry.getKey().tenant().value()).thenComparing(entry->entry.getKey().module())).forEach(entry->resources.add(describe("tenant="+entry.getKey().tenant().value()+" module="+entry.getKey().module(),entry.getValue())));
  int attempts=0,skipped=0;
  for(var reader:resources)for(var target:resources){if(reader==target)continue;if(!reader.server().equals(target.server())){skipped++;continue;}
   try(var connection=reader.source().getConnection();var statement=connection.createStatement()){
    var candidates=new LinkedHashSet<>(target.tables());
    // Shared schemas may contain the reader's own tables, so their ownership cannot be inferred here.
    if(!reader.schema().equals(target.schema()))try(var query=connection.prepareStatement("SELECT table_name FROM information_schema.tables WHERE table_schema=? AND table_type IN ('BASE TABLE','VIEW')")){
     query.setString(1,target.schema());try(var result=query.executeQuery()){while(result.next())candidates.add(result.getString(1));}
    }
    for(var table:candidates) {attempts++;String query="SELECT 1 FROM "+quote(target.schema())+"."+quote(table)+" LIMIT 0";
     try(var ignored=statement.executeQuery(query)){throw new IllegalStateException("cross-resource read allowed: reader="+reader.label()+" target="+target.label()+" table="+table);}
     catch(SQLException denied){if(denied.getErrorCode()!=1044&&denied.getErrorCode()!=1142&&denied.getErrorCode()!=1143)throw new IllegalStateException("read audit could not determine access: reader="+reader.label()+" target="+target.label(),denied);}
    }
   }catch(SQLException failure){throw new IllegalStateException("read audit connection unavailable: "+reader.label(),failure);}
  }
  if(attempts==0)throw new IllegalStateException("no comparable resource pairs on the same MySQL server");
  output.println("Read isolation audit passed: denied table/view reads="+attempts+", cross-server resource pairs not tested="+skipped+". Objects visible to the target and, across different schemas, the reader were checked; shared-schema ownership, hidden objects, write privileges and topology are not verified.");
 }
 private static Resource describe(String label,DataSource source){
  try(var connection=source.getConnection();var statement=connection.createStatement()){
   String server,schema;try(var result=statement.executeQuery("SELECT @@server_uuid, DATABASE()")){if(!result.next())throw new IllegalStateException("database identity unavailable: "+label);server=result.getString(1);schema=result.getString(2);if(server==null||schema==null)throw new IllegalStateException("database identity unavailable: "+label);}
   var tables=new ArrayList<String>();boolean baseTable=false;try(var result=statement.executeQuery("SELECT table_name,table_type FROM information_schema.tables WHERE table_schema=DATABASE() AND table_type IN ('BASE TABLE','VIEW') ORDER BY table_name")){while(result.next()){tables.add(result.getString(1));if("BASE TABLE".equals(result.getString(2)))baseTable=true;}}
   if(!baseTable)throw new IllegalStateException("no visible base tables to audit: "+label);
   for(var table:tables)try(var ignored=statement.executeQuery("SELECT 1 FROM "+quote(schema)+"."+quote(table)+" LIMIT 0")){};
   return new Resource(label,source,server,schema,List.copyOf(tables));
  }catch(SQLException failure){throw new IllegalStateException("unable to inspect readable base tables: "+label,failure);}
 }
 private static String quote(String identifier){return "`"+identifier.replace("`","``")+"`";}
}
