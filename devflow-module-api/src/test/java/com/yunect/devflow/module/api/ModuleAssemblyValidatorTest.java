package com.yunect.devflow.module.api;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModuleAssemblyValidatorTest {

    private final ModuleAssemblyValidator validator = new ModuleAssemblyValidator();
    private final ProductAssemblyPlanner planner = new ProductAssemblyPlanner(validator);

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

    @Test
    void rejectsDisabledFoundationModule() {
        var security = selection(module("security", 1), ModuleRole.FOUNDATION, false);

        assertThatThrownBy(() -> planner.plan(List.of(security)))
                .isInstanceOf(ModuleAssemblyException.class)
                .hasMessageContaining("foundation")
                .hasMessageContaining("security")
                .hasMessageContaining("disabled");
    }

    @Test
    void omitsDisabledOptionalBusinessModule() {
        var security = selection(module("security", 1), ModuleRole.FOUNDATION, true);
        var project = selection(module("project", 1, requires("security", 1)), ModuleRole.BUSINESS, true);
        var ai = selection(module("ai", 1, requires("project", 1)), ModuleRole.BUSINESS, false);

        var plan = planner.plan(List.of(ai, project, security));

        assertThat(plan.startupOrder()).containsExactly("security", "project");
    }

    @Test
    void rejectsEnabledBusinessModuleWithDisabledDependency() {
        var security = selection(module("security", 1), ModuleRole.FOUNDATION, true);
        var project = selection(module("project", 1, requires("security", 1)), ModuleRole.BUSINESS, false);
        var workItem = selection(module("work-item", 1, requires("project", 1)), ModuleRole.BUSINESS, true);

        assertThatThrownBy(() -> planner.plan(List.of(workItem, project, security)))
                .isInstanceOf(ModuleAssemblyException.class)
                .hasMessageContaining("work-item")
                .hasMessageContaining("project")
                .hasMessageContaining("missing");
    }

    private static ModuleDescriptor module(String id, int major, ModuleRequirement... requirements) {
        return new ModuleDescriptor(id, new ApiVersion(major, 0, 0), Set.of(requirements));
    }

    private static ModuleRequirement requires(String moduleId, int apiMajor) {
        return new ModuleRequirement(moduleId, apiMajor);
    }

    private static ModuleSelection selection(
            ModuleDescriptor descriptor,
            ModuleRole role,
            boolean enabled) {
        return new ModuleSelection(descriptor, role, enabled);
    }
}

