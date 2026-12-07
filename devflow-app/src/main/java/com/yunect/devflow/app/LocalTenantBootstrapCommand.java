package com.yunect.devflow.app;

import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.local.LocalAccountStore;
import com.yunect.devflow.tenant.internal.JdbcTenantBootstrap;
import java.io.Console;
import java.util.Arrays;
import java.util.Map;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;

/** Offline setup for the first tenant; the owner must authenticate locally. */
final class LocalTenantBootstrapCommand {
    private LocalTenantBootstrapCommand() { }
    static void run(Map<String, String> env, Console console) {
        if (console == null) throw new IllegalStateException("an interactive console is required");
        if (!"shared".equals(env.getOrDefault("DEVFLOW_DATA_ISOLATION_MODE", "shared")))
            throw new IllegalStateException("only shared database mode is supported");
        var url = required(env, "SPRING_DATASOURCE_URL");
        if (!url.startsWith("jdbc:mysql://")) throw new IllegalArgumentException("a MySQL JDBC URL is required");
        var source = new DriverManagerDataSource(url, required(env, "SPRING_DATASOURCE_USERNAME"), required(env, "SPRING_DATASOURCE_PASSWORD"));
        var username = console.readLine("本地账号登录名: ");
        char[] password = null;
        try {
            password = console.readPassword("本地账号密码: ");
            var account = new LocalAccountStore(source, new Pbkdf2PasswordHasher()).authenticate(username, password)
                    .orElseThrow(() -> new IllegalArgumentException("authentication failed"));
            var tenant = new TenantId(console.readLine("租户标识（小写字母、数字、下划线或连字符）: "));
            var name = console.readLine("租户名称: ");
            new JdbcTenantBootstrap(source).createFirst(tenant, name,
                    new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER, account.toString(), true));
            console.printf("首个租户已创建，本地账号已成为租户管理员。%n");
        } finally { if (password != null) Arrays.fill(password, '\0'); }
    }
    private static String required(Map<String, String> env, String key) {
        var value = env.get(key);
        if (value == null || value.isBlank()) throw new IllegalArgumentException(key + " is required");
        return value;
    }
}
