package com.yunect.devflow.requirement.api;

import java.util.List;

public record RequirementPage(List<RequirementVersion> items, String nextCursor) {
    public RequirementPage { items = List.copyOf(items); }
}
