package com.yunect.devflow.app;

import com.yunect.devflow.security.local.LocalAccountBootstrap;
import com.yunect.devflow.security.local.LocalAccountStore;
import java.io.Console;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;

/** Offline command. Requires an existing migrated database and an interactive console. */
final class LocalAccountBootstrapCommand {
    private LocalAccountBootstrapCommand() { }
    static void run(Map<String, String> env, Console console) {
        if (console == null) throw new IllegalStateException("an interactive console is required");
        if (!"shared".equals(env.getOrDefault("DEVFLOW_DATA_ISOLATION_MODE", "shared")))
            throw new IllegalStateException("only shared database mode is supported");
        String url = required(env, "SPRING_DATASOURCE_URL");
        if (!url.startsWith("jdbc:mysql://")) throw new IllegalArgumentException("a MySQL JDBC URL is required");
        var source = new DriverManagerDataSource(url, required(env, "SPRING_DATASOURCE_USERNAME"), required(env, "SPRING_DATASOURCE_PASSWORD"));
        String username = console.readLine("登录名: ");
        char[] password = null, confirmation = null;
        try {
            password = console.readPassword("初始密码（至少12个字符，包含字母和数字）: ");
            confirmation = console.readPassword("再次输入初始密码: ");
            if (password == null || confirmation == null || !Arrays.equals(password, confirmation))
                throw new IllegalArgumentException("passwords do not match");
            var id = UUID.randomUUID();
            new LocalAccountBootstrap(source, new LocalAccountStore(source, new Pbkdf2PasswordHasher())).createFirst(id, username, password);
            console.printf("本地账号已创建，主体 ID：%s。账号尚未关联租户或项目权限。%n", id);
        } finally {
            if (password != null) Arrays.fill(password, '\0');
            if (confirmation != null) Arrays.fill(confirmation, '\0');
        }
    }
    private static String required(Map<String, String> env, String key) {
        String value = env.get(key);
        if (value == null || value.isBlank()) throw new IllegalArgumentException(key + " is required");
        return value;
    }
}
