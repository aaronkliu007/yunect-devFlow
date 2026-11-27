package com.yunect.devflow.time.api;
import java.time.LocalDate;
import java.util.UUID;
public record TimeEntryFilter(LocalDate from, LocalDate to, UUID workItemId, String actorIssuer, String actorSubject, String activity, boolean activeOnly, boolean voidedOnly) {
    public TimeEntryFilter(LocalDate from, LocalDate to, UUID workItemId, String actorIssuer, String actorSubject) { this(from,to,workItemId,actorIssuer,actorSubject,null,false); }
    public TimeEntryFilter(LocalDate from, LocalDate to, UUID workItemId, String actorIssuer, String actorSubject, String activity, boolean activeOnly) { this(from,to,workItemId,actorIssuer,actorSubject,activity,activeOnly,false); }
    public TimeEntryFilter {
        if (from != null && to != null && from.isAfter(to)) throw new IllegalArgumentException("invalid date range");
        if ((actorIssuer == null) != (actorSubject == null)) throw new IllegalArgumentException("complete actor identity required");
        if (actorIssuer != null && (actorIssuer.isBlank() || actorSubject.isBlank())) throw new IllegalArgumentException("complete actor identity required");
        if (activity != null && (activity.isBlank() || activity.length()>80 || !activity.equals(activity.strip()))) throw new IllegalArgumentException("invalid activity");
        if (activeOnly && voidedOnly) throw new IllegalArgumentException("conflicting time entry status");
    }
}
