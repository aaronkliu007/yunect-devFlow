package com.yunect.devflow.security.local;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Product login fixed-window counters shared by all instances using this database. */
public final class LocalLoginThrottle {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final int accountLimit,clientLimit;
    private final long windowSeconds;
    public LocalLoginThrottle(DataSource source,int accountLimit,int clientLimit,Duration window) {
        jdbc=new JdbcTemplate(Objects.requireNonNull(source));tx=new TransactionTemplate(new DataSourceTransactionManager(source));
        if(accountLimit<1 || accountLimit>100000 || clientLimit<1 || clientLimit>100000)throw new IllegalArgumentException("invalid login limit");
        Objects.requireNonNull(window);
        if(window.isNegative() || window.isZero() || window.getNano()!=0 || window.compareTo(Duration.ofDays(1))>0)throw new IllegalArgumentException("invalid login window");
        this.accountLimit=accountLimit;this.clientLimit=clientLimit;this.windowSeconds=window.toSeconds();
    }
    /** Client address must come from the trusted transport, not an unchecked forwarding header. */
    public boolean allow(String username,InetAddress client) {
        Objects.requireNonNull(client,"client address is required");
        String bounded=username!=null && username.matches("[a-z0-9][a-z0-9._-]{0,63}")?username:"invalid";
        String account=key("account:"+bounded),address=key("client:"+HexFormat.of().formatHex(client.getAddress()));
        String[] ordered={account,address};Arrays.sort(ordered);
        return Boolean.TRUE.equals(tx.execute(status -> {
            for(var bucket:ordered) jdbc.update("INSERT INTO local_auth_login_buckets(bucket_key,attempts,window_end) VALUES (?,1,DATE_ADD(UTC_TIMESTAMP(6), INTERVAL ? SECOND)) ON DUPLICATE KEY UPDATE attempts=IF(window_end<=UTC_TIMESTAMP(6),1,LEAST(attempts+1,2147483647)),window_end=IF(window_end<=UTC_TIMESTAMP(6),DATE_ADD(UTC_TIMESTAMP(6), INTERVAL ? SECOND),window_end)",bucket,windowSeconds,windowSeconds);
            int accounts=jdbc.queryForObject("SELECT attempts FROM local_auth_login_buckets WHERE bucket_key=?",Integer.class,account);
            int clients=jdbc.queryForObject("SELECT attempts FROM local_auth_login_buckets WHERE bucket_key=?",Integer.class,address);
            return accounts<=accountLimit && clients<=clientLimit;
        }));
    }
    private static String key(String value) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
}
