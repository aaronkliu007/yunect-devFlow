package com.yunect.devflow.app;

import com.yunect.devflow.security.local.LocalAccountBootstrap;
import com.yunect.devflow.security.local.LocalAccountStore;
import java.io.Console;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import org.yunect.foundation.security.Pbkdf2PasswordHasher;

/** Offline command. Requires an existing migrated database and an interactive console. */
final class LocalAccountBootstrapCommand {
    private LocalAccountBootstrapCommand() {}

    static void run(Map<String, String> env, Console console) {
        run(env, console, false);
    }

    static void runAdditional(Map<String, String> env, Console console) {
        run(env, console, true);
    }

    private static void run(Map<String, String> env, Console console, boolean additional) {
        if (console == null) throw new IllegalStateException("an interactive console is required");
        var source = LocalCommandDataSource.from(LocalTenantBootstrapCommand.loadConfiguration(env));
        String username = console.readLine("登录名: ");
        char[] password = null, confirmation = null;
        try {
            password = console.readPassword("初始密码（至少12个字符，包含字母和数字）: ");
            confirmation = console.readPassword("再次输入初始密码: ");
            if (password == null || confirmation == null || !Arrays.equals(password, confirmation))
                throw new IllegalArgumentException("passwords do not match");
            var id = UUID.randomUUID();
            var bootstrap =
                    new LocalAccountBootstrap(source, new LocalAccountStore(source, new Pbkdf2PasswordHasher()));
            if (additional) bootstrap.createAdditional(id, username, password);
            else bootstrap.createFirst(id, username, password);
            console.printf("本地账号已创建，主体 ID：%s。账号尚未关联租户或项目权限。%n", id);
        } finally {
            if (password != null) Arrays.fill(password, '\0');
            if (confirmation != null) Arrays.fill(confirmation, '\0');
        }
    }

}
