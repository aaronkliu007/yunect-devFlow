package com.yunect.devflow.workitem.api;

import java.util.Objects;
import java.util.UUID;

public record WorkItemId(UUID value) {

    public WorkItemId {
        value = Objects.requireNonNull(value, "value must not be null");
    }
}

