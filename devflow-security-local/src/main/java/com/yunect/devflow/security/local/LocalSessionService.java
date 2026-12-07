package com.yunect.devflow.security.local;

import java.nio.charset.StandardCharsets;
import java.net.InetAddress;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Internal opaque sessions; HTTP delivery remains a separate responsibility. */
public final class LocalSessionService {
    private final JdbcTemplate jdbc;
    private final LocalAccountStore accounts;
    private final LocalLoginThrottle throttle;
    private final long ttlSeconds;
    private final SecureRandom random=new SecureRandom();
    private final TransactionTemplate transactions;

    public LocalSessionService(DataSource source,LocalAccountStore accounts,Duration ttl,LocalLoginThrottle throttle) {
        jdbc=new JdbcTemplate(Objects.requireNonNull(source));this.accounts=Objects.requireNonNull(accounts);
        transactions=new TransactionTemplate(new DataSourceTransactionManager(source));
        this.throttle=Objects.requireNonNull(throttle);
        Objects.requireNonNull(ttl);
        if (ttl.isNegative() || ttl.isZero() || ttl.getNano()!=0 || ttl.compareTo(Duration.ofHours(12))>0)
            throw new IllegalArgumentException("invalid session duration");
        ttlSeconds=ttl.toSeconds();
    }
    public Optional<String> login(String username,char[] password,InetAddress client) {
        if (!throttle.allow(username,client)) return Optional.empty();
        return transactions.execute(status->{
            accounts.lockForLogin(username);
            var account=accounts.authenticate(username,password);
            if (account.isEmpty()) return Optional.empty();
            byte[] bytes=new byte[32];random.nextBytes(bytes);
            var token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            int inserted=jdbc.update("INSERT INTO local_auth_sessions(token_hash,account_id,created_at,expires_at) SELECT ?,id,UTC_TIMESTAMP(6),DATE_ADD(UTC_TIMESTAMP(6), INTERVAL ? SECOND) FROM local_accounts WHERE id=? AND status='ACTIVE'",hash(token),ttlSeconds,account.get().toString());
            return inserted==1?Optional.of(token):Optional.empty();
        });
    }
    public Optional<UUID> authenticate(String token) {
        if (!validToken(token)) return Optional.empty();
        return jdbc.query("SELECT a.id FROM local_auth_sessions s JOIN local_accounts a ON a.id=s.account_id WHERE s.token_hash=? AND s.expires_at>UTC_TIMESTAMP(6) AND a.status='ACTIVE'",
                (rs,n)->UUID.fromString(rs.getString(1)),hash(token)).stream().findFirst();
    }
    public void logout(String token) {
        if (validToken(token)) jdbc.update("DELETE FROM local_auth_sessions WHERE token_hash=?",hash(token));
    }
    private static boolean validToken(String token) { return token!=null && token.matches("[A-Za-z0-9_-]{43}"); }
    private static String hash(String token) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII))); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
