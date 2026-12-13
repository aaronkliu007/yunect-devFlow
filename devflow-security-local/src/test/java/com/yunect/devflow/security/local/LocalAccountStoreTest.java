package com.yunect.devflow.security.local;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class LocalAccountStoreTest {
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("local_auth_test").withUsername("local_auth").withPassword("test_password");
 @Test void existingVersionFiveAccountsRemainUsableAfterProfileMigration() throws Exception {
  try(var connection=java.sql.DriverManager.getConnection(DB.getJdbcUrl(),"root","test_password");var sql=connection.createStatement()){sql.execute("CREATE DATABASE local_profile_upgrade");}
  var ds=new DriverManagerDataSource(DB.getJdbcUrl().replace("/local_auth_test","/local_profile_upgrade"),"root","test_password");
  org.flywaydb.core.Flyway.configure().dataSource(ds).locations("classpath:db/migration/local_auth").table("flyway_local_auth_schema_history").baselineOnMigrate(true).baselineVersion("0").target("5").load().migrate();
  var accounts=new LocalAccountStore(ds,new Pbkdf2PasswordHasher());var id=UUID.randomUUID();char[] password="DevFlow-test-2026".toCharArray();accounts.create(id,"existing-user",password);
  LocalAccountSchema.migrate(ds);assertEquals("existing-user",accounts.displayName(id));assertEquals(id,accounts.authenticate("existing-user",password).orElseThrow());accounts.setDisplayName(id,"林晓");assertEquals("林晓",accounts.displayName(id));
 }
 @Test void chineseProfileNamesWorkWhenDatabaseDefaultIsLatin1() throws Exception {
  try(var connection=java.sql.DriverManager.getConnection(DB.getJdbcUrl(),"root","test_password");var sql=connection.createStatement()){sql.execute("CREATE DATABASE local_profile_latin CHARACTER SET latin1 COLLATE latin1_swedish_ci");}
  var ds=new DriverManagerDataSource(DB.getJdbcUrl().replace("/local_auth_test","/local_profile_latin"),"root","test_password");LocalAccountSchema.migrate(ds);var accounts=new LocalAccountStore(ds,new Pbkdf2PasswordHasher());var id=UUID.randomUUID();accounts.create(id,"latin-user","DevFlow-test-2026".toCharArray());accounts.setDisplayName(id,"林晓");assertEquals("林晓",accounts.displayName(id));assertEquals(id,accounts.search("林晓").getFirst().id());
 }
 @Test void profileNameIsSearchableAndDoesNotChangeLoginIdentity(){
  var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());LocalAccountSchema.migrate(ds);var accounts=new LocalAccountStore(ds,new Pbkdf2PasswordHasher());var id=UUID.randomUUID();char[] password="DevFlow-test-2026".toCharArray();accounts.create(id,"profile-user",password);
  assertEquals("profile-user",accounts.displayName(id));accounts.setDisplayName(id," 林晓 ");assertEquals("林晓",accounts.displayName(id));assertEquals("profile-user",accounts.names(java.util.List.of(id)).get(id));assertEquals("林晓",accounts.displayNames(java.util.List.of(id)).get(id));assertEquals(id,accounts.search("林晓").getFirst().id());assertEquals(id,accounts.authenticate("profile-user",password).orElseThrow());
  assertThrows(IllegalArgumentException.class,()->accounts.setDisplayName(id,"bad\nname"));accounts.setDisplayName(id,"");assertEquals("profile-user",accounts.displayName(id));accounts.disable(id);assertThrows(IllegalArgumentException.class,()->accounts.setDisplayName(id,"林晓"));
 }
 @Test void offlineResetReplacesPasswordAndRevokesOnlyThatAccountsCredentials() throws Exception {
  var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());LocalAccountSchema.migrate(ds);
  var accounts=new LocalAccountStore(ds,new Pbkdf2PasswordHasher());var alice=UUID.randomUUID();var bob=UUID.randomUUID();
  char[] old="DevFlow-test-2026".toCharArray(),replacement="NewPassword-2027".toCharArray();
  accounts.create(alice,"reset-alice",old);accounts.create(bob,"reset-bob",old);
  var sessions=new LocalSessionService(ds,accounts,java.time.Duration.ofHours(1),new LocalLoginThrottle(ds,10,60,java.time.Duration.ofMinutes(10)));
  var ip=java.net.InetAddress.getLoopbackAddress();var aliceToken=sessions.login("reset-alice",old,ip).orElseThrow();var bobToken=sessions.login("reset-bob",old,ip).orElseThrow();
  var keys=new LocalApiKeyService(ds);var aliceKey=keys.issue(alice,"test",java.util.Set.of("work-items:read"),java.time.Duration.ofDays(1)).secret();var bobKey=keys.issue(bob,"test",java.util.Set.of("work-items:read"),java.time.Duration.ofDays(1)).secret();
  assertTrue(accounts.resetPasswordOffline("reset-alice",replacement));
  assertTrue(accounts.authenticate("reset-alice",old).isEmpty());assertEquals(alice,accounts.authenticate("reset-alice",replacement).orElseThrow());
  assertTrue(sessions.authenticate(aliceToken).isEmpty());assertTrue(keys.authenticate(aliceKey).isEmpty());
  assertEquals(bob,sessions.authenticate(bobToken).orElseThrow());assertTrue(keys.authenticate(bobKey).isPresent());
  assertFalse(accounts.resetPasswordOffline("unknown",replacement));
  accounts.disable(alice);assertFalse(accounts.resetPasswordOffline("reset-alice",replacement));
 }
 @Test void concurrentPasswordChangeCannotLeaveAnOldPasswordSession() throws Exception {
  var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());LocalAccountSchema.migrate(ds);
  var normal=new Pbkdf2PasswordHasher();var accounts=new LocalAccountStore(ds,normal);var id=UUID.randomUUID();
  char[] old="DevFlow-test-2026".toCharArray(),replacement="NewPassword-2027".toCharArray();accounts.create(id,"concurrent-password-user",old);
  var verifying=new java.util.concurrent.CountDownLatch(1);var resume=new java.util.concurrent.CountDownLatch(1);
  var blocking=new org.yunect.foundation.security.PasswordHasher(){public String hash(char[] p){return normal.hash(p);}public boolean verify(char[] p,String hash){verifying.countDown();try{if(!resume.await(10,java.util.concurrent.TimeUnit.SECONDS))throw new IllegalStateException("timeout");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}return normal.verify(p,hash);}};
  var sessions=new LocalSessionService(ds,new LocalAccountStore(ds,blocking),java.time.Duration.ofHours(1),new LocalLoginThrottle(ds,10,60,java.time.Duration.ofMinutes(10)));
  var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
  try {
   var login=pool.submit(()->sessions.login("concurrent-password-user",old,java.net.InetAddress.getLoopbackAddress()).orElseThrow());
   assertTrue(verifying.await(10,java.util.concurrent.TimeUnit.SECONDS));var changing=pool.submit(()->accounts.changePassword(id,old,replacement));
   assertThrows(java.util.concurrent.TimeoutException.class,()->changing.get(500,java.util.concurrent.TimeUnit.MILLISECONDS));
   resume.countDown();var token=login.get(20,java.util.concurrent.TimeUnit.SECONDS);assertTrue(changing.get(20,java.util.concurrent.TimeUnit.SECONDS));
   assertTrue(sessions.authenticate(token).isEmpty());assertTrue(accounts.authenticate("concurrent-password-user",old).isEmpty());assertEquals(id,accounts.authenticate("concurrent-password-user",replacement).orElseThrow());
  } finally {resume.countDown();pool.shutdownNow();}
 }
 @Test void throttlesAccountsAndClientsAcrossInstancesAndConcurrentAttempts() throws Exception {
  var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());LocalAccountSchema.migrate(ds);
  var accounts=new LocalAccountStore(ds,new Pbkdf2PasswordHasher());char[] password="DevFlow-test-2026".toCharArray();accounts.create(UUID.randomUUID(),"rate-user",password);
  var a=new LocalSessionService(ds,accounts,java.time.Duration.ofHours(1),new LocalLoginThrottle(ds,3,5,java.time.Duration.ofMinutes(10)));
  var b=new LocalSessionService(ds,accounts,java.time.Duration.ofHours(1),new LocalLoginThrottle(ds,3,5,java.time.Duration.ofMinutes(10)));
  var address=java.net.InetAddress.getByName("192.0.2.10");var other=java.net.InetAddress.getByName("192.0.2.11");
  assertTrue(a.login("rate-user",password,address).isPresent());assertTrue(b.login("rate-user",password,address).isPresent());assertTrue(a.login("rate-user",password,address).isPresent());
  assertTrue(b.login("rate-user",password,address).isEmpty());assertTrue(a.login("rate-user",password,other).isEmpty());
  new JdbcTemplate(ds).update("UPDATE local_auth_login_buckets SET window_end=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND");assertTrue(b.login("rate-user",password,address).isPresent());
  accounts.create(UUID.randomUUID(),"parallel-user",password);var pool=java.util.concurrent.Executors.newFixedThreadPool(8);var start=new java.util.concurrent.CountDownLatch(1);
  try {var jobs=new java.util.ArrayList<java.util.concurrent.Future<java.util.Optional<String>>>();for(int i=0;i<8;i++){var service=i%2==0?a:b;jobs.add(pool.submit(()->{start.await();return service.login("parallel-user",password,other);}));}start.countDown();int success=0;for(var job:jobs)if(job.get(30,java.util.concurrent.TimeUnit.SECONDS).isPresent())success++;assertEquals(3,success);}finally{pool.shutdownNow();}
  accounts.create(UUID.randomUUID(),"ip-user",password);var shared=java.net.InetAddress.getByName("192.0.2.12");var distinct=java.net.InetAddress.getByName("192.0.2.13");
  for(int i=0;i<5;i++)assertTrue(a.login("unknown"+i,password,shared).isEmpty());
  assertTrue(b.login("ip-user",password,shared).isEmpty());assertTrue(b.login("ip-user",password,distinct).isPresent());
 }
 @Test void localSessionsExpireAndAreRevokedWhenAccountIsDisabled() {
  var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());LocalAccountSchema.migrate(ds);
  var accounts=new LocalAccountStore(ds,new Pbkdf2PasswordHasher());var id=UUID.randomUUID();char[] password="DevFlow-test-2026".toCharArray();accounts.create(id,"session-user",password);
  var sessions=new LocalSessionService(ds,accounts,java.time.Duration.ofHours(1),new LocalLoginThrottle(ds,10,60,java.time.Duration.ofMinutes(10)));var ip=java.net.InetAddress.getLoopbackAddress();
  assertTrue(sessions.login("session-user","wrong-password-2026".toCharArray(),ip).isEmpty());
  var first=sessions.login("session-user",password,ip).orElseThrow();var second=sessions.login("session-user",password,ip).orElseThrow();assertNotEquals(first,second);
  assertEquals(id,sessions.authenticate(first).orElseThrow());assertTrue(sessions.authenticate(first+"x").isEmpty());
  var stored=new JdbcTemplate(ds).queryForList("SELECT token_hash FROM local_auth_sessions",String.class);assertFalse(stored.contains(first));assertFalse(stored.contains(second));
  sessions.logout(first);assertTrue(sessions.authenticate(first).isEmpty());assertEquals(id,sessions.authenticate(second).orElseThrow());
  assertEquals(id,new LocalSessionService(ds,accounts,java.time.Duration.ofHours(1),new LocalLoginThrottle(ds,10,60,java.time.Duration.ofMinutes(10))).authenticate(second).orElseThrow());
  accounts.disable(id);assertTrue(sessions.authenticate(second).isEmpty());assertTrue(sessions.login("session-user",password,ip).isEmpty());
  new JdbcTemplate(ds).update("UPDATE local_accounts SET status='ACTIVE' WHERE id=?",id.toString());
  assertTrue(sessions.authenticate(second).isEmpty());
  var expiring=sessions.login("session-user",password,ip).orElseThrow();new JdbcTemplate(ds).update("UPDATE local_auth_sessions SET expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND");assertTrue(sessions.authenticate(expiring).isEmpty());
  assertThrows(IllegalArgumentException.class,()->new LocalSessionService(ds,accounts,java.time.Duration.ofDays(2),new LocalLoginThrottle(ds,10,60,java.time.Duration.ofMinutes(10))));
 }
 @Test void authenticatesOnlyActiveLocalAccountsWithoutStoringPasswords() {
  var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());LocalAccountSchema.migrate(ds);
  var accounts=new LocalAccountStore(ds,new Pbkdf2PasswordHasher());var id=UUID.randomUUID();char[] password="DevFlow-test-2026".toCharArray();
  accounts.create(id,"alice",password);
  assertEquals(id,accounts.authenticate("alice",password).orElseThrow());
  assertTrue(accounts.authenticate("alice","wrong-password-2026".toCharArray()).isEmpty());
  assertTrue(accounts.authenticate("missing",password).isEmpty());
  assertTrue(accounts.authenticate("ALICE",password).isEmpty());
  String hash=new JdbcTemplate(ds).queryForObject("SELECT password_hash FROM local_accounts WHERE id=?",String.class,id.toString());
  assertNotNull(hash);assertFalse(hash.contains(new String(password)));
  assertThrows(IllegalArgumentException.class,()->accounts.create(UUID.randomUUID(),"alice",password));
  new JdbcTemplate(ds).update("UPDATE local_accounts SET status='DISABLED' WHERE id=?",id.toString());
  assertTrue(accounts.authenticate("alice",password).isEmpty());
 }
}
