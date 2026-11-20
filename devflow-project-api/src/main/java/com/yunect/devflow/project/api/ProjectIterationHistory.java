package com.yunect.devflow.project.api;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
public record ProjectIterationHistory(List<Event> items,Long nextCursor) {
 public ProjectIterationHistory { items=List.copyOf(items); }
 public record Event(UUID requestId,long revision,String action,String name,LocalDate startDate,LocalDate endDate,String status,String actorSubject,Instant occurredAt) {}
}
