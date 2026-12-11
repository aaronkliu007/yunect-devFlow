package com.yunect.devflow.app;

import com.yunect.devflow.security.api.TenantId;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BackupResourceInventoryTest {
    @Test void inventoriesAllDistinctDatabasesAndRefusesCrossServerOrMissingTenants() {
        var team = new TenantId("team");
        var sources = Map.of(
                new TenantModuleDataSources.Key(team, "project"), new BackupResourceInventory.Identity("server", "project_db"),
                new TenantModuleDataSources.Key(team, "work-item"), new BackupResourceInventory.Identity("server", "work_db"),
                new TenantModuleDataSources.Key(team, "time"), new BackupResourceInventory.Identity("server", "work_db"));
        var control = new BackupResourceInventory.Identity("server", "control_db");
        var inventory = BackupResourceInventory.inventory(control, sources, Set.of("team"));
        assertEquals(3, inventory.size());
        assertEquals(2, inventory.stream().filter(item -> "team".equals(item.tenant())).count());
        var json = tools.jackson.databind.json.JsonMapper.builder().build().readTree(
                tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsBytes(inventory));
        assertEquals("control", json.get(0).get("name").asString());
        assertEquals("control_db", json.get(0).get("database").asString());
        assertTrue(json.get(0).get("tenant").isNull());
        var wrapped = tools.jackson.databind.json.JsonMapper.builder().build().readTree(
                tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsBytes(new BackupResourceInventory.Inventory("11111111-1111-1111-1111-111111111111", inventory)));
        assertEquals("11111111-1111-1111-1111-111111111111", wrapped.get("serverUuid").asString());
        assertEquals(3, wrapped.get("databases").size());
        assertEquals(inventory, BackupResourceInventory.inventory(control, sources, Set.of("team")));
        assertThrows(IllegalStateException.class, () -> BackupResourceInventory.inventory(control, sources, Set.of("team", "missing")));
        assertThrows(IllegalStateException.class, () -> BackupResourceInventory.inventory(new BackupResourceInventory.Identity("other", "control_db"), sources, Set.of("team")));
    }
}
