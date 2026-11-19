package com.yunect.devflow.time.api;
import java.time.LocalDate;
import java.util.UUID;
public record TimeEntryFilter(LocalDate from, LocalDate to, UUID workItemId, String actorIssuer, String actorSubject) {
    public TimeEntryFilter {
        if (from != null && to != null && from.isAfter(to)) throw new IllegalArgumentException("invalid date range");
        if ((actorIssuer == null) != (actorSubject == null)) throw new IllegalArgumentException("complete actor identity required");
        if (actorIssuer != null && (actorIssuer.isBlank() || actorSubject.isBlank())) throw new IllegalArgumentException("complete actor identity required");
    }
}
