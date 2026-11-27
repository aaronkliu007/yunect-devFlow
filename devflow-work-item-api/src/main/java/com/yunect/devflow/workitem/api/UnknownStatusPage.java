package com.yunect.devflow.workitem.api;

import java.util.List;
import java.util.UUID;

/** Read-only diagnostic projection; the raw value is never a valid transition. */
public record UnknownStatusPage(List<Entry> items, UUID nextCursor) {
    public UnknownStatusPage { items = List.copyOf(items); }
    public record Entry(UUID id, String title, String rawStatus, long version) {}
}
