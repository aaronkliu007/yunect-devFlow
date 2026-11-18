package com.yunect.devflow.module.api;

import java.util.Collection;
import java.util.Objects;

public final class ProductAssemblyPlanner {

    private final ModuleAssemblyValidator validator;

    public ProductAssemblyPlanner(ModuleAssemblyValidator validator) {
        this.validator = Objects.requireNonNull(validator, "validator must not be null");
    }

    public AssemblyPlan plan(Collection<ModuleSelection> selections) {
        Objects.requireNonNull(selections, "selections must not be null");
        selections.stream()
                .filter(selection -> selection.role() == ModuleRole.FOUNDATION)
                .filter(selection -> !selection.enabled())
                .findFirst()
                .ifPresent(selection -> {
                    throw new ModuleAssemblyException(
                            "foundation module %s cannot be disabled"
                                    .formatted(selection.descriptor().id()));
                });

        return validator.validate(selections.stream()
                .filter(ModuleSelection::enabled)
                .map(ModuleSelection::descriptor)
                .toList());
    }
}
