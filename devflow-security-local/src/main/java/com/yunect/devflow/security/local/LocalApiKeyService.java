package com.yunect.devflow.security.local;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/** Keys are bound to a local account; project authorization is checked by the called API. */
public final class LocalApiKeyService {
    private static final Set<String> ALLOWED=Set.of("work-items:read","work-items:write","requirements:read","requirements:write","test-cases:read");
    private final JdbcTemplate jdbc;
    private final SecureRandom random=new SecureRandom();
    public LocalApiKeyService(DataSource source){jdbc=new JdbcTemplate(Objects.requireNonNull(source));}
    public record Issued(UUID id,String secret) { @Override public String toString(){return "Issued[id="+id+", secret=<redacted>]";} }
    public record Identity(UUID keyId,UUID accountId,Set<String> scopes) { public Identity{scopes=Set.copyOf(scopes);} }
    public record KeyView(UUID id,String name,Set<String> scopes,java.time.Instant createdAt,java.time.Instant expiresAt,String status) {
        public KeyView { scopes=Set.copyOf(scopes); }
    }
    /** Only metadata belonging to the authenticated owner is returned. */
    public List<KeyView> list(UUID owner) {
        Objects.requireNonNull(owner);
        return jdbc.query("SELECT id,name,scopes,created_at,expires_at,CASE WHEN revoked_at IS NOT NULL THEN 'REVOKED' WHEN expires_at<=UTC_TIMESTAMP(6) THEN 'EXPIRED' ELSE 'ACTIVE' END FROM local_api_keys WHERE account_id=? ORDER BY created_at DESC,id DESC",
            (rs,n)->new KeyView(UUID.fromString(rs.getString(1)),rs.getString(2),Set.of(rs.getString(3).split(",")),
                rs.getTimestamp(4,Calendar.getInstance(TimeZone.getTimeZone("UTC"))).toInstant(),
                rs.getTimestamp(5,Calendar.getInstance(TimeZone.getTimeZone("UTC"))).toInstant(),rs.getString(6)),owner.toString());
    }
    /** The caller must authenticate and authorize the owner before issuing. */
    public Issued issue(UUID owner,String name,Set<String> scopes,Duration lifetime) {
        Objects.requireNonNull(owner);Objects.requireNonNull(scopes);Objects.requireNonNull(lifetime);
        if(name==null || name.isBlank() || name.length()>120 || name.chars().anyMatch(Character::isISOControl)
                || scopes.isEmpty() || !ALLOWED.containsAll(scopes) || lifetime.isNegative() || lifetime.isZero()
                || lifetime.getNano()!=0 || lifetime.compareTo(Duration.ofDays(90))>0) throw new IllegalArgumentException("invalid API key request");
        byte[] bytes=new byte[32];random.nextBytes(bytes);String secret="dfk_"+Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        UUID id=UUID.randomUUID();String selected=scopes.stream().sorted().collect(java.util.stream.Collectors.joining(","));
        int inserted=jdbc.update("INSERT INTO local_api_keys(id,account_id,name,key_hash,scopes,created_at,expires_at) SELECT ?,id,?,?,?,UTC_TIMESTAMP(6),DATE_ADD(UTC_TIMESTAMP(6), INTERVAL ? SECOND) FROM local_accounts WHERE id=? AND status='ACTIVE'",id.toString(),name,hash(secret),selected,lifetime.toSeconds(),owner.toString());
        if(inserted!=1)throw new IllegalArgumentException("account unavailable");
        return new Issued(id,secret);
    }
    public Optional<Identity> authenticate(String secret) {
        if(secret==null || !secret.matches("dfk_[A-Za-z0-9_-]{43}"))return Optional.empty();
        return jdbc.query("SELECT k.id,k.account_id,k.scopes FROM local_api_keys k JOIN local_accounts a ON a.id=k.account_id WHERE k.key_hash=? AND k.revoked_at IS NULL AND k.expires_at>UTC_TIMESTAMP(6) AND a.status='ACTIVE'",
                (rs,n)->new Identity(UUID.fromString(rs.getString(1)),UUID.fromString(rs.getString(2)),Set.of(rs.getString(3).split(","))),hash(secret)).stream().findFirst();
    }
    /** Revocation is owner-scoped and is safe to repeat. */
    public void revoke(UUID owner,UUID key) {
        Objects.requireNonNull(owner);Objects.requireNonNull(key);
        jdbc.update("UPDATE local_api_keys SET revoked_at=UTC_TIMESTAMP(6) WHERE id=? AND account_id=? AND revoked_at IS NULL",key.toString(),owner.toString());
    }
    private static String hash(String value) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII)));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
}
