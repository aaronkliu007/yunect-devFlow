package com.yunect.devflow.module.api;

import java.util.List;
import java.util.Objects;

public record AssemblyPlan(List<String> startupOrder) {

    public AssemblyPlan {
        startupOrder = List.copyOf(Objects.requireNonNull(startupOrder, "startupOrder must not be null"));
    }
}

