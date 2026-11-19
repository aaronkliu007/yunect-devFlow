package com.yunect.devflow.time.api;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import com.yunect.devflow.workitem.api.WorkItemId;
public record TimeEntryCorrection(LocalDate workDate, BigDecimal hours, String activity, String description, String reason) {
    public TimeEntryCorrection {
        var validation = new TimeEntryCommand(UUID.fromString("00000000-0000-0000-0000-000000000000"), new WorkItemId(UUID.fromString("00000000-0000-0000-0000-000000000000")), workDate, hours, activity, description);
        activity = validation.activity(); description = validation.description();
        if (reason == null || reason.isBlank() || reason.strip().length() > 500) throw new IllegalArgumentException("correction reason required");
        reason = reason.strip();
    }
}
