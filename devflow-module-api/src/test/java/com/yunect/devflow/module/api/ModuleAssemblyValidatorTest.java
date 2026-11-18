package com.yunect.devflow.module.api;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModuleAssemblyValidatorTest {

    private final ModuleAssemblyValidator validator = new ModuleAssemblyValidator();

    @Test
    void rejectsMissingRequiredModule() {
        var workItem = module("work-item", 1, requires("project", 1));

        assertThatThrownBy(() -> validator.validate(List.of(workItem)))
                .isInstanceOf(ModuleAssemblyException.class)
                .hasMessageContaining("work-item")
                .hasMessageContaining("project")
                .hasMessageContaining("missing");
    }

    @Test
    void rejectsIncompatibleApiMajorVersion() {
        var project = module("project", 2);
        var workItem = module("work-item", 1, requires("project", 1));

        assertThatThrownBy(() -> validator.validate(List.of(project, workItem)))
                .isInstanceOf(ModuleAssemblyException.class)
                .hasMessageContaining("work-item")
                .hasMessageContaining("project")
                .hasMessageContaining("requires API major 1")
                .hasMessageContaining("provides 2");
    }

    @Test
    void rejectsDependencyCycle() {
        var project = module("project", 1, requires("work-item", 1));
        var workItem = module("work-item", 1, requires("project", 1));

        assertThatThrownBy(() -> validator.validate(List.of(project, workItem)))
                .isInstanceOf(ModuleAssemblyException.class)
                .hasMessageContaining("cycle")
                .hasMessageContaining("project")
                .hasMessageContaining("work-item");
    }

    @Test
    void rejectsDuplicateModuleIdentifiers() {
        var first = module("project", 1);
        var second = module("project", 1);

        assertThatThrownBy(() -> validator.validate(List.of(first, second)))
                .isInstanceOf(ModuleAssemblyException.class)
                .hasMessageContaining("duplicate")
                .hasMessageContaining("project");
    }

    @Test
    void ordersDependenciesBeforeConsumers() {
        var platform = module("platform", 1);
        var project = module("project", 1, requires("platform", 1));
        var workItem = module("work-item", 1, requires("project", 1));

        var plan = validator.validate(List.of(workItem, project, platform));

        assertThat(plan.startupOrder()).containsExactly("platform", "project", "work-item");
    }

    private static ModuleDescriptor module(String id, int major, ModuleRequirement... requirements) {
        return new ModuleDescriptor(id, new ApiVersion(major, 0, 0), Set.of(requirements));
    }

    private static ModuleRequirement requires(String moduleId, int apiMajor) {
        return new ModuleRequirement(moduleId, apiMajor);
    }
}

