package com.yunect.devflow.app;

import com.yunect.devflow.security.local.LocalAccountStore;
import java.io.Console;
import java.util.Arrays;
import java.util.Map;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;

/** Offline operator action; operating-system access and database credentials authorize the operation. */
final class LocalPasswordResetCommand {
    private LocalPasswordResetCommand() { }
    static void run(Map<String,String> env, Console console) {
        if (console == null) throw new IllegalStateException("an interactive console is required");
        if (!"shared".equals(env.getOrDefault("DEVFLOW_DATA_ISOLATION_MODE", "shared")))
            throw new IllegalStateException("only shared database mode is supported");
        String url = required(env, "SPRING_DATASOURCE_URL");
        if (!url.startsWith("jdbc:mysql://")) throw new IllegalArgumentException("a MySQL JDBC URL is required");
        var source = new DriverManagerDataSource(url, required(env, "SPRING_DATASOURCE_USERNAME"), required(env, "SPRING_DATASOURCE_PASSWORD"));
        String username = console.readLine("要重置的登录名: ");
        String confirmation = console.readLine("重置会使该账号已有会话和 API 密钥失效，输入登录名确认: ");
        if (username == null || !username.equals(confirmation)) throw new IllegalArgumentException("account confirmation does not match");
        char[] password = null, repeated = null;
        try {
            password = console.readPassword("新密码（至少12个字符，包含字母和数字）: ");
            repeated = console.readPassword("再次输入新密码: ");
            if (password == null || repeated == null || !Arrays.equals(password, repeated)) throw new IllegalArgumentException("passwords do not match");
            if (!new LocalAccountStore(source, new Pbkdf2PasswordHasher()).resetPasswordOffline(username, password))
                throw new IllegalArgumentException("account unavailable");
            console.printf("密码已重置，已有会话和 API 密钥已失效。%n");
        } finally {
            if (password != null) Arrays.fill(password, '\0');
            if (repeated != null) Arrays.fill(repeated, '\0');
        }
    }
    private static String required(Map<String,String> env, String key) {
        String value=env.get(key); if (value==null || value.isBlank()) throw new IllegalArgumentException(key+" is required"); return value;
    }
}
