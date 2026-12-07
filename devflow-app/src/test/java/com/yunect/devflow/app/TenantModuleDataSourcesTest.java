package com.yunect.devflow.app;

import com.yunect.devflow.security.api.*;
import org.junit.jupiter.api.Test;
import javax.sql.DataSource;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class TenantModuleDataSourcesTest {
    private final TenantId a = new TenantId("a"), b = new TenantId("b");
    private final TrustedRequestContext actor = new TrustedRequestContext(new SubjectRef("iss", "alice", true), a, "request");

    @Test void selectsOnlyExplicitTenantAndModuleWithoutFallback() {
        DataSource projectA = mock(DataSource.class), workA = mock(DataSource.class), projectB = mock(DataSource.class);
        var entries = new HashMap<TenantModuleDataSources.Key, DataSource>();
        entries.put(new TenantModuleDataSources.Key(a, "project"), projectA);
        entries.put(new TenantModuleDataSources.Key(a, "work-item"), workA);
        entries.put(new TenantModuleDataSources.Key(b, "project"), projectB);
        var registry = new TenantModuleDataSources(entries);
        entries.clear();
        assertSame(projectA, registry.require(actor, a, "project"));
        assertSame(workA, registry.require(actor, a, "work-item"));
        assertThrows(TenantAccessDeniedException.class, () -> registry.require(actor, b, "project"));
        assertThrows(TenantAccessDeniedException.class, () -> registry.require(null, a, "project"));
        assertThrows(TenantAccessDeniedException.class, () -> registry.require(new TrustedRequestContext(new SubjectRef("iss", "alice", false), a, "r"), a, "project"));
        assertThrows(IllegalStateException.class, () -> registry.require(actor, a, "missing"));
        assertThrows(IllegalStateException.class, () -> registry.require(new TrustedRequestContext(new SubjectRef("iss", "bob", true), b, "r"), b, "work-item"));
    }

    @Test void rejectsInvalidConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new TenantModuleDataSources.Key(a, " "));
        assertThrows(NullPointerException.class, () -> new TenantModuleDataSources.Key(null, "project"));
        assertThrows(NullPointerException.class, () -> new TenantModuleDataSources(null));
        assertThrows(NullPointerException.class, () -> new TenantModuleDataSources(Map.of(new TenantModuleDataSources.Key(a, "project"), mock(DataSource.class))).require(actor, a, null));
    }

    @Test void rejectsSameDataSourceInstanceForDifferentTenantOrModule() {
        DataSource shared = mock(DataSource.class);
        var differentTenant = Map.of(new TenantModuleDataSources.Key(a, "project"), shared,
                new TenantModuleDataSources.Key(b, "project"), shared);
        var differentModule = Map.of(new TenantModuleDataSources.Key(a, "project"), shared,
                new TenantModuleDataSources.Key(a, "work-item"), shared);
        assertThrows(IllegalArgumentException.class, () -> new TenantModuleDataSources(differentTenant));
        assertThrows(IllegalArgumentException.class, () -> new TenantModuleDataSources(differentModule));
    }
}
