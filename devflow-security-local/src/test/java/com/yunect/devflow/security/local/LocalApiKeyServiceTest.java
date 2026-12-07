package com.yunect.devflow.security.local;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers class LocalApiKeyServiceTest {
 @Container static final MySQLContainer DB=new MySQLContainer("mysql:8.4.13").withDatabaseName("apikey_test").withUsername("apikey_test").withPassword("test_password");
 @Test void keyHasOwnerScopesExpiryAndCanBeRevoked() {
  var ds=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());LocalAccountSchema.migrate(ds);
  var accounts=new LocalAccountStore(ds,new Pbkdf2PasswordHasher());var owner=UUID.randomUUID();var other=UUID.randomUUID();
  accounts.create(owner,"api-owner","DevFlow-test-2026".toCharArray());accounts.create(other,"api-other","DevFlow-test-2026".toCharArray());
  var keys=new LocalApiKeyService(ds);var issued=keys.issue(owner,"msgFlow",Set.of("work-items:read"),Duration.ofDays(7));
  assertEquals("msgFlow",keys.list(owner).getFirst().name());assertTrue(keys.list(other).isEmpty());
  assertTrue(issued.secret().startsWith("dfk_"));assertFalse(issued.toString().contains(issued.secret()));
  var identity=keys.authenticate(issued.secret()).orElseThrow();assertEquals(owner,identity.accountId());assertEquals(Set.of("work-items:read"),identity.scopes());
  assertFalse(new JdbcTemplate(ds).queryForObject("SELECT key_hash FROM local_api_keys WHERE id=?",String.class,issued.id().toString()).contains(issued.secret()));
  keys.revoke(other,issued.id());assertTrue(keys.authenticate(issued.secret()).isPresent());
  keys.revoke(owner,issued.id());assertTrue(keys.authenticate(issued.secret()).isEmpty());
  assertEquals("REVOKED",keys.list(owner).getFirst().status());
  var caseKey=keys.issue(owner,"case lookup",Set.of("test-cases:read"),Duration.ofDays(7));
  assertEquals(Set.of("test-cases:read"),keys.authenticate(caseKey.secret()).orElseThrow().scopes());
  var expired=keys.issue(owner,"temporary",Set.of("requirements:read"),Duration.ofDays(1));new JdbcTemplate(ds).update("UPDATE local_api_keys SET expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND WHERE id=?",expired.id().toString());assertTrue(keys.authenticate(expired.secret()).isEmpty());
  assertThrows(IllegalArgumentException.class,()->keys.issue(owner,"invalid",Set.of("admin"),Duration.ofDays(1)));
  var disabled=keys.issue(owner,"disabled",Set.of("work-items:read"),Duration.ofDays(1));accounts.disable(owner);assertTrue(keys.authenticate(disabled.secret()).isEmpty());
 }
}
