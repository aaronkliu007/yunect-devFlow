package com.yunect.devflow.app;

import java.util.List;
import java.util.Objects;

public record AssemblyStatus(String productVersion, List<String> modules, List<String> capabilities) {

    public AssemblyStatus {
        productVersion = Objects.requireNonNull(productVersion, "productVersion must not be null");
        modules = List.copyOf(Objects.requireNonNull(modules, "modules must not be null"));
        capabilities = List.copyOf(Objects.requireNonNull(capabilities, "capabilities must not be null"));
    }
}
