package com.yunect.devflow.requirement.api;

import java.util.List;

public record RequirementHistoryPage(List<RequirementVersion> items, Long nextBefore) {
    public RequirementHistoryPage { items = List.copyOf(items); }
}
