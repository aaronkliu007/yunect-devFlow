package com.yunect.devflow.app;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.yunect.devflow.security.api.TenantId;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;

/** Explicitly bounded, closeable tenant-module pools; full application isolation remains gated. */
final class TenantModuleResourcePools implements AutoCloseable {
 record Spec(String tenant,String module,String url,String username,String password,int maxPoolSize) {
  @Override public String toString(){return "Spec[tenant="+tenant+", module="+module+", credentials=<redacted>]";}
 }
 private final List<HikariDataSource> pools;
 private final TenantModuleDataSources sources;
 private TenantModuleResourcePools(List<HikariDataSource> pools,TenantModuleDataSources sources){this.pools=List.copyOf(pools);this.sources=sources;}
 TenantModuleDataSources sources(){return sources;}

 static TenantModuleResourcePools open(Environment environment){
  return open(environment,"devflow.data-isolation");
 }
 static TenantModuleResourcePools open(Environment environment,String prefix){
  Objects.requireNonNull(environment);
  if(!List.of("devflow.data-isolation","devflow.migration").contains(prefix))throw new IllegalArgumentException("invalid resource configuration prefix");
  List<Spec> specs;
  int budget;
  try {
   var binder=Binder.get(environment);
   specs=binder.bind(prefix+".resources",Bindable.listOf(Spec.class)).orElse(List.of());
   budget=binder.bind(prefix+".max-connections",Integer.class).orElse(0);
  } catch(RuntimeException invalid){throw new IllegalArgumentException("invalid tenant resource configuration");}
  return open(specs,budget);
 }
 static TenantModuleResourcePools open(List<Spec> specs,int budget){
  validate(specs,budget);
  var pools=new ArrayList<HikariDataSource>();var mapping=new HashMap<TenantModuleDataSources.Key,HikariDataSource>();
  try {
   for(var spec:specs){
    var config=new HikariConfig();config.setJdbcUrl(spec.url());config.setUsername(spec.username());config.setPassword(spec.password());
    config.setMaximumPoolSize(spec.maxPoolSize());config.setMinimumIdle(0);config.setInitializationFailTimeout(5000);
    var pool=new HikariDataSource(config);pools.add(pool);mapping.put(new TenantModuleDataSources.Key(new TenantId(spec.tenant()),spec.module()),pool);
   }
   return new TenantModuleResourcePools(pools,TenantModuleDataSources.withVerifiedMySqlIdentities(mapping));
  } catch(RuntimeException failure){pools.forEach(HikariDataSource::close);throw new IllegalStateException("unable to initialize isolated tenant resources");}
 }
 static void validate(List<Spec> specs,int budget){
  if(specs==null || specs.isEmpty() || specs.size()>128 || budget<1 || budget>512)throw new IllegalArgumentException("invalid tenant resources");
  var keys=new HashSet<TenantModuleDataSources.Key>();long total=0;
  for(var spec:specs){
   if(spec==null || spec.tenant()==null || !spec.tenant().matches("[a-z0-9][a-z0-9_-]{0,63}") || spec.module()==null || !spec.module().matches("[a-z][a-z0-9-]{0,63}")
      || spec.username()==null || spec.username().isBlank() || spec.password()==null || spec.password().isEmpty() || spec.maxPoolSize()<1 || spec.maxPoolSize()>10 || !validUrl(spec.url()))throw new IllegalArgumentException("invalid tenant resource");
   if(!keys.add(new TenantModuleDataSources.Key(new TenantId(spec.tenant()),spec.module())))throw new IllegalArgumentException("duplicate tenant resource");
   total+=spec.maxPoolSize();
  }
  if(total>budget)throw new IllegalArgumentException("tenant resource connection budget exceeded");
 }
 private static boolean validUrl(String url){
  try {
   if(url==null || !url.startsWith("jdbc:mysql://") || url.length()>2048 || url.chars().anyMatch(Character::isISOControl))return false;
   var uri=URI.create(url.substring(5));
   if(uri.getHost()==null || uri.getRawUserInfo()!=null || uri.getRawFragment()!=null || uri.getRawPath()==null || uri.getRawPath().length()<2 || uri.getRawPath().substring(1).contains("/"))return false;
   if(uri.getRawQuery()!=null)for(var item:uri.getRawQuery().split("&")){
    var key=URLDecoder.decode(item.split("=",2)[0],StandardCharsets.UTF_8);
    if(key.equalsIgnoreCase("user") || key.equalsIgnoreCase("password"))return false;
   }
   return true;
  } catch(RuntimeException invalid){return false;}
 }
 @Override public void close(){pools.forEach(HikariDataSource::close);}
}
