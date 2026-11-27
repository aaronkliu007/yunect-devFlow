package com.yunect.devflow.capacity.api;

import com.yunect.devflow.project.api.ProjectRef;
import java.math.BigDecimal;
import java.util.Map;

public interface DailyCapacityCalculationPort {
    DailyCapacity calculate(BigDecimal standardHours, BigDecimal approvedLeaveHours, BigDecimal approvedOvertimeHours, Map<ProjectRef,BigDecimal> projectReportedHours, boolean reportingDataComplete);
}
