package com.yunect.devflow.capacity.api;

import com.yunect.devflow.project.api.ProjectRef;
import java.math.BigDecimal;
import java.util.Map;

/** A calculation of known facts; reported hours are not confirmed capacity allocation. */
public record DailyCapacity(BigDecimal availableHours, Map<ProjectRef,BigDecimal> reportedHours,
        BigDecimal totalReportedHours, BigDecimal unattributedHours, BigDecimal excessReportedHours) {
    public DailyCapacity { reportedHours=Map.copyOf(reportedHours); }
}
