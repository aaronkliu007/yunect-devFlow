package com.yunect.devflow.security.local;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.yunect.foundation.security.PasswordHasher;

/** Internal account storage; callers must authorize creation before exposing it via an API. */
public final class LocalAccountStore {
    private final JdbcTemplate jdbc;
    private final PasswordHasher hasher;
    private final String dummyHash;
    private final TransactionTemplate transactions;

    public LocalAccountStore(DataSource source, PasswordHasher hasher) {
        jdbc=new JdbcTemplate(Objects.requireNonNull(source));
        transactions=new TransactionTemplate(new DataSourceTransactionManager(source));
        this.hasher=Objects.requireNonNull(hasher);
        char[] dummy="DevFlow-dummy-2026".toCharArray();
        try { dummyHash=hasher.hash(dummy); } finally { Arrays.fill(dummy,'\0'); }
    }

    public void create(UUID id,String username,char[] password) {
        Objects.requireNonNull(id,"id is required");
        if (!validUsername(username) || password==null || password.length>1024) throw new IllegalArgumentException("invalid account");
        char[] copy=password.clone();
        try {
            String hash=hasher.hash(copy);
            jdbc.update("INSERT INTO local_accounts(id,username,password_hash,status,created_at) VALUES (?,?,?,'ACTIVE',UTC_TIMESTAMP(6))",id.toString(),username,hash);
        } catch (DuplicateKeyException duplicate) { throw new IllegalArgumentException("account already exists"); }
        finally { Arrays.fill(copy,'\0'); }
    }

    public Optional<UUID> authenticate(String username,char[] password) {
        if (password==null || password.length>1024) return Optional.empty();
        record Credential(UUID id,String hash,boolean active) {}
        var rows=validUsername(username) ? jdbc.query("SELECT id,password_hash,status FROM local_accounts WHERE BINARY username=BINARY ?",
                (rs,n)->new Credential(UUID.fromString(rs.getString(1)),rs.getString(2),"ACTIVE".equals(rs.getString(3))),username) : java.util.List.<Credential>of();
        var value=rows.isEmpty()?null:rows.getFirst(); char[] copy=password.clone();
        try {
            boolean matches=hasher.verify(copy,value==null?dummyHash:value.hash());
            return matches && value!=null && value.active()?Optional.of(value.id()):Optional.empty();
        } finally { Arrays.fill(copy,'\0'); }
    }

    /** Resolve an active account under a caller-owned transaction after administrative authorization. */
    public Optional<UUID> lockActiveByUsername(String username) {
        if (!validUsername(username)) return Optional.empty();
        var ids=jdbc.query("SELECT id FROM local_accounts WHERE BINARY username=BINARY ? AND status='ACTIVE' FOR UPDATE",
                (rs,n)->UUID.fromString(rs.getString(1)),username);
        return ids.stream().findFirst();
    }

    /** Resolve a login name only after the caller has checked directory access. */
    public Optional<UUID> findByUsername(String username) {
        if (!validUsername(username)) return Optional.empty();
        return jdbc.query("SELECT id FROM local_accounts WHERE BINARY username=BINARY ?",(rs,n)->UUID.fromString(rs.getString(1)),username).stream().findFirst();
    }

    /** Must be called in the session-issuance transaction so a password change cannot race login. */
    void lockForLogin(String username) {
        if(validUsername(username))jdbc.query("SELECT id FROM local_accounts WHERE username=? FOR UPDATE",rs->{},username);
    }

    /** Reauthenticates and invalidates every existing session in the same account transaction. */
    public boolean changePassword(UUID id,char[] current,char[] replacement) {
        Objects.requireNonNull(id);if(current==null || replacement==null || current.length>1024 || replacement.length<12 || replacement.length>1024)throw new IllegalArgumentException("invalid password");
        char[] oldCopy=current.clone(),newCopy=replacement.clone();
        try {
            return Boolean.TRUE.equals(transactions.execute(status->{
                var hashes=jdbc.query("SELECT password_hash FROM local_accounts WHERE id=? AND status='ACTIVE' FOR UPDATE",(rs,n)->rs.getString(1),id.toString());
                if(hashes.size()!=1 || !hasher.verify(oldCopy,hashes.getFirst()))return false;
                String updated=hasher.hash(newCopy);
                jdbc.update("UPDATE local_accounts SET password_hash=? WHERE id=? AND status='ACTIVE'",updated,id.toString());
                jdbc.update("DELETE FROM local_auth_sessions WHERE account_id=?",id.toString());
                return true;
            }));
        } finally {Arrays.fill(oldCopy,'\0');Arrays.fill(newCopy,'\0');}
    }

    /** For an operator-authenticated offline command only; revokes existing sessions and keys. */
    public boolean resetPasswordOffline(String username, char[] replacement) {
        if (!validUsername(username) || replacement == null || replacement.length < 12 || replacement.length > 1024)
            throw new IllegalArgumentException("invalid account or password");
        char[] copy = replacement.clone();
        try {
            return Boolean.TRUE.equals(transactions.execute(status -> {
                var ids = jdbc.query("SELECT id FROM local_accounts WHERE BINARY username=BINARY ? AND status='ACTIVE' FOR UPDATE", (rs,n) -> rs.getString(1), username);
                if (ids.size() != 1) return false;
                String id = ids.getFirst();
                jdbc.update("UPDATE local_accounts SET password_hash=? WHERE id=?", hasher.hash(copy), id);
                jdbc.update("DELETE FROM local_auth_sessions WHERE account_id=?", id);
                jdbc.update("UPDATE local_api_keys SET revoked_at=UTC_TIMESTAMP(6) WHERE account_id=? AND revoked_at IS NULL", id);
                return true;
            }));
        } finally { Arrays.fill(copy, '\0'); }
    }

    /** Directory lookup returns no password material; callers must apply tenant authorization. */
    public record AccountChoice(UUID id,String username,String displayName) { }
    public java.util.List<AccountChoice> search(String query) {
        if(query==null || query.isBlank() || query.strip().length()>80)throw new IllegalArgumentException("invalid search");
        return jdbc.query("SELECT id,username,COALESCE(display_name,username) FROM local_accounts WHERE status='ACTIVE' AND (LOCATE(BINARY ?, BINARY username)>0 OR LOCATE(?,display_name)>0) ORDER BY BINARY username LIMIT 101",
            (rs,n)->new AccountChoice(UUID.fromString(rs.getString(1)),rs.getString(2),rs.getString(3)),query.strip().toLowerCase(java.util.Locale.ROOT),query.strip());
    }
    /** An account's own display name is shared across its authorized projects. */
    public String displayName(UUID id) {
        Objects.requireNonNull(id);
        return jdbc.query("SELECT COALESCE(display_name,username) FROM local_accounts WHERE id=? AND status='ACTIVE'",(rs,n)->rs.getString(1),id.toString()).stream().findFirst().orElseThrow(()->new IllegalArgumentException("account unavailable"));
    }
    public void setDisplayName(UUID id,String value) {
        Objects.requireNonNull(id);
        String name=value==null?null:value.strip();
        if(name!=null && (name.codePointCount(0,name.length())>80 || name.codePoints().anyMatch(Character::isISOControl)))throw new IllegalArgumentException("invalid display name");
        if(name!=null && name.isEmpty())name=null;
        int changed=jdbc.update("UPDATE local_accounts SET display_name=? WHERE id=? AND status='ACTIVE'",name,id.toString());
        if(changed==0)displayName(id);
    }
    public java.util.Map<UUID,String> displayNames(java.util.List<UUID> ids) {
        Objects.requireNonNull(ids);if(ids.size()>100||ids.stream().anyMatch(Objects::isNull))throw new IllegalArgumentException("invalid accounts");
        if(ids.isEmpty())return java.util.Map.of();
        String slots=String.join(",",java.util.Collections.nCopies(ids.size(),"?"));var result=new java.util.HashMap<UUID,String>();
        jdbc.query("SELECT id,COALESCE(display_name,username) FROM local_accounts WHERE status='ACTIVE' AND id IN ("+slots+")",rs->{result.put(UUID.fromString(rs.getString(1)),rs.getString(2));},ids.stream().map(UUID::toString).toArray());return java.util.Map.copyOf(result);
    }
    public java.util.Map<UUID,String> names(java.util.List<UUID> ids) {
        Objects.requireNonNull(ids);if(ids.size()>100||ids.stream().anyMatch(Objects::isNull))throw new IllegalArgumentException("invalid accounts");
        if(ids.isEmpty())return java.util.Map.of();
        String slots=String.join(",",java.util.Collections.nCopies(ids.size(),"?"));
        var result=new java.util.HashMap<UUID,String>();
        jdbc.query("SELECT id,username FROM local_accounts WHERE status='ACTIVE' AND id IN ("+slots+")",rs->{result.put(UUID.fromString(rs.getString(1)),rs.getString(2));},ids.stream().map(UUID::toString).toArray());
        return java.util.Map.copyOf(result);
    }

    /** Administrative authorization is required before invoking this internal method. */
    public void disable(UUID id) {
        Objects.requireNonNull(id,"id is required");
        transactions.executeWithoutResult(status -> {
            jdbc.update("UPDATE local_accounts SET status='DISABLED' WHERE id=?",id.toString());
            jdbc.update("DELETE FROM local_auth_sessions WHERE account_id=?",id.toString());
            jdbc.update("UPDATE local_api_keys SET revoked_at=UTC_TIMESTAMP(6) WHERE account_id=? AND revoked_at IS NULL",id.toString());
        });
    }

    private static boolean validUsername(String value) { return value!=null && value.matches("[a-z0-9][a-z0-9._-]{0,63}"); }
}
