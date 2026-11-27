package com.yunect.devflow.capacity.api;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TrustedRequestContext;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
public interface ProjectCapacitySnapshotPort {
 record Member(String issuer,String subject,BigDecimal plannedHours,BigDecimal reportedHours){}
 record Snapshot(UUID id,LocalDate date,Instant capturedAt,String zone,List<Member> members){public Snapshot{members=List.copyOf(members);}}
 Snapshot get(TrustedRequestContext actor,ProjectRef project,LocalDate date);
 /** Internal scheduler boundary; creates no historical backfill outside the configured window. */
 Snapshot capture(TrustedRequestContext actor,ProjectRef project,LocalDate date);
}
