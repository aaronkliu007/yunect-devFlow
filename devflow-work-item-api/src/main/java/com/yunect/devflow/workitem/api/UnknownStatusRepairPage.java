package com.yunect.devflow.workitem.api;

import java.util.List;

public record UnknownStatusRepairPage(List<UnknownStatusRepair> items, Long nextBefore) {
    public UnknownStatusRepairPage { items=List.copyOf(items); }
}
