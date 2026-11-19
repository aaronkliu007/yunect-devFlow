package com.yunect.devflow.time.api;

import com.yunect.devflow.workitem.api.WorkItemId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TimeEntryCommandTest {
    @Test void validatesWorkDateHoursAndActivity() {
        var id = UUID.randomUUID(); var workItem = new WorkItemId(UUID.randomUUID()); var date = LocalDate.of(2026, 11, 19);
        assertEquals(new BigDecimal("1.50"), new TimeEntryCommand(id, workItem, date, new BigDecimal("1.50"), "研发", "完成接口").hours());
        assertThrows(IllegalArgumentException.class, () -> new TimeEntryCommand(id, workItem, date, BigDecimal.ZERO, "研发", ""));
        assertThrows(IllegalArgumentException.class, () -> new TimeEntryCommand(id, workItem, date, new BigDecimal("24.01"), "研发", ""));
        assertThrows(IllegalArgumentException.class, () -> new TimeEntryCommand(id, workItem, date, new BigDecimal("1.001"), "研发", ""));
        assertThrows(IllegalArgumentException.class, () -> new TimeEntryCommand(id, workItem, date, BigDecimal.ONE, " ", ""));
    }
}
