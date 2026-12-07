package com.yunect.devflow.app;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MigrationCommandArgumentsTest {
    @Test void invalidMigrationArgumentsCannotStartTheWebApplication() {
        assertThrows(IllegalArgumentException.class, () -> DevFlowApplication.main(new String[]{"--devflow-migrate"}));
        assertThrows(IllegalArgumentException.class, () -> DevFlowApplication.main(new String[]{"--devflow-migrate=core,unknown"}));
        assertThrows(IllegalArgumentException.class, () -> DevFlowApplication.main(new String[]{"--devflow-migrate=core", "--server.port=0"}));
        assertThrows(IllegalArgumentException.class, () -> DevFlowApplication.main(new String[]{"--devflow-migrate-core", "--server.port=0"}));
    }
}
