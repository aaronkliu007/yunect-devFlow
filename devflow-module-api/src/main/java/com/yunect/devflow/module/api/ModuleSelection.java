package com.yunect.devflow.module.api;

import java.util.Objects;

public record ModuleSelection(ModuleDescriptor descriptor, ModuleRole role, boolean enabled) {

    public ModuleSelection {
        descriptor = Objects.requireNonNull(descriptor, "descriptor must not be null");
        role = Objects.requireNonNull(role, "role must not be null");
    }
}
