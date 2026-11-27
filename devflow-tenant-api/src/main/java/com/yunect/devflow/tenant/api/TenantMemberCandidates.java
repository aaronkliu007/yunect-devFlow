package com.yunect.devflow.tenant.api;

import java.util.List;

public record TenantMemberCandidates(List<TenantMemberCandidate> items, boolean incomplete) {
    public TenantMemberCandidates { items = List.copyOf(items); }
}
