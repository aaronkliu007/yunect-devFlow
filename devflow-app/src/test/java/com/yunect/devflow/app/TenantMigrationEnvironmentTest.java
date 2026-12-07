package com.yunect.devflow.app;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;

class TenantMigrationEnvironmentTest {
    @Test void acceptsEnvironmentVariableResourceNames() {
        var env=new MockEnvironment();
        env.getPropertySources().addFirst(new SystemEnvironmentPropertySource("systemEnvironment",Map.of(
                "DEVFLOW_MIGRATION_RESOURCES_0_TENANT","tenant-a","DEVFLOW_MIGRATION_RESOURCES_0_MODULE","requirement",
                "DEVFLOW_MIGRATION_RESOURCES_0_URL","jdbc:mysql://localhost/test","DEVFLOW_MIGRATION_RESOURCES_0_USERNAME","migration",
                "DEVFLOW_MIGRATION_RESOURCES_0_PASSWORD","test-password","DEVFLOW_MIGRATION_RESOURCES_0_MAXPOOLSIZE","1","DEVFLOW_MIGRATION_MAXCONNECTIONS","2")));
        var binder=Binder.get(env);var bound=binder.bind("devflow.migration.resources",Bindable.listOf(TenantModuleResourcePools.Spec.class)).orElseThrow(()->new IllegalStateException("missing migration resources"));
        assertEquals(1,bound.size());assertEquals("requirement",bound.getFirst().module());assertEquals(1,bound.getFirst().maxPoolSize());assertEquals(2,binder.bind("devflow.migration.max-connections",Integer.class).orElse(0));
    }
}
