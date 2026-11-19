package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.time.api.*;
import com.yunect.devflow.workitem.api.WorkItemId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TimeEntryCsvExportTest {
    @Test void exportsAllPagesAndNeutralizesSpreadsheetFormulas() {
        var service = mock(TimeEntryService.class); var tenant = new TenantId("tenant"); var project = new ProjectRef(tenant,"p");
        var actor = new TrustedRequestContext(new SubjectRef("issuer","alice",true),tenant,"request"); var filter = new TimeEntryFilter(null,null,null,null,null);
        var id = UUID.randomUUID(); var entry = new TimeEntryView(id,new WorkItemId(UUID.randomUUID()),LocalDate.of(2026,11,19),new BigDecimal("1.50"),"研发", "  =HYPERLINK(\"evil\")",1,false);
        var row = new ProjectTimeEntry(entry,"issuer","alice");
        when(service.projectPage(eq(actor),eq(project),eq(filter),isNull(),eq(100))).thenReturn(new TimeEntryPage(List.of(row),"cursor"));
        when(service.projectPage(eq(actor),eq(project),eq(filter),eq("cursor"),eq(100))).thenReturn(new TimeEntryPage(List.of(row),null));
        var csv = new TimeEntryCsvExport(service).export(actor,project,filter,true);
        assertTrue(csv.startsWith("\uFEFF")); assertTrue(csv.contains("'  =HYPERLINK(")); assertTrue(csv.contains("\"\"evil\"\""));
        assertEquals(2, csv.split(id.toString(),-1).length - 1);
        verify(service,never()).myPage(any(),any(),any(),any(),anyInt());
    }
    @Test void exportPropagatesPermissionDenialInsteadOfReturningAFile() {
        var service = mock(TimeEntryService.class); var tenant = new TenantId("tenant"); var project = new ProjectRef(tenant,"p");
        var actor = new TrustedRequestContext(new SubjectRef("issuer","alice",true),tenant,"request"); var filter = new TimeEntryFilter(null,null,null,null,null);
        when(service.projectPage(any(),any(),any(),any(),anyInt())).thenThrow(new ProjectAccessDeniedException("denied"));
        assertThrows(ProjectAccessDeniedException.class, () -> new TimeEntryCsvExport(service).export(actor,project,filter,true));
    }
    @Test void refusesAnOversizedExportWithoutReturningPartialData() {
        var service = mock(TimeEntryService.class); var tenant = new TenantId("tenant"); var project = new ProjectRef(tenant,"p");
        var actor = new TrustedRequestContext(new SubjectRef("issuer","alice",true),tenant,"request"); var filter = new TimeEntryFilter(null,null,null,null,null);
        var entry = new TimeEntryView(UUID.randomUUID(),new WorkItemId(UUID.randomUUID()),LocalDate.of(2026,11,19),BigDecimal.ONE,"研发","",1,false);
        var counter = new java.util.concurrent.atomic.AtomicInteger();
        when(service.myPage(any(),any(),any(),any(),anyInt())).thenAnswer(call -> new TimeEntryPage(java.util.Collections.nCopies(100,new ProjectTimeEntry(entry,"issuer","alice")), "cursor" + counter.incrementAndGet()));
        assertThrows(IllegalArgumentException.class, () -> new TimeEntryCsvExport(service).export(actor,project,filter,false));
        assertEquals(100, counter.get());
    }
}
