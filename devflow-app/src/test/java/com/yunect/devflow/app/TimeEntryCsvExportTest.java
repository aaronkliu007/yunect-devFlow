package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.time.api.*;
import com.yunect.devflow.workitem.api.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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
        var second = new TimeEntryView(UUID.randomUUID(),entry.workItemId(),entry.workDate(),entry.hours(),entry.activity(),entry.description(),entry.version(),entry.voided());
        when(service.projectPage(eq(actor),eq(project),eq(filter),eq("cursor"),eq(100))).thenReturn(new TimeEntryPage(List.of(new ProjectTimeEntry(second,"issuer","alice")),null));
        var csv = new TimeEntryCsvExport(service).export(actor,project,filter,true);
        assertTrue(csv.startsWith("\uFEFF")); assertTrue(csv.contains("'  =HYPERLINK(")); assertTrue(csv.contains("\"\"evil\"\""));
        assertEquals(1, csv.split(id.toString(),-1).length - 1); assertTrue(csv.contains(second.id().toString()));
        verify(service,never()).myPage(any(),any(),any(),any(),anyInt());
    }
    @Test void exportsWorkItemPublicCodeAndRejectsRevokedWorkItemAccess() {
        var service=mock(TimeEntryService.class);var work=mock(WorkItemQueryService.class);var tenant=new TenantId("tenant");var project=new ProjectRef(tenant,"p");
        var actor=new TrustedRequestContext(new SubjectRef("issuer","alice",true),tenant,"request");var filter=new TimeEntryFilter(null,null,null,null,null);var id=UUID.randomUUID();
        var entry=new TimeEntryView(UUID.randomUUID(),new WorkItemId(id),LocalDate.of(2026,11,19),BigDecimal.ONE,"研发","",1,false);
        when(service.projectPage(actor,project,filter,null,100)).thenReturn(new TimeEntryPage(List.of(new ProjectTimeEntry(entry,"issuer","alice")),null));
        var item=new WorkItemView(new WorkItemId(id),project,"缺陷",WorkItemStatus.TODO,1,null,null,WorkItemType.DEFECT);
        when(work.publicNumbers(actor,project,List.of(id))).thenReturn(Map.of(id,123L));
        when(work.batchWithPlans(actor,project,List.of(id))).thenReturn(Map.of(id,new PlannedWorkItemPage.Entry(item,WorkItemPriority.NORMAL,null,null)));
        var exporter=new TimeEntryCsvExport(service,work);var csv=exporter.export(actor,project,filter,true);
        assertTrue(csv.contains("BUG-00123"));assertTrue(csv.contains(id.toString()));
        when(work.publicNumbers(actor,project,List.of(id))).thenThrow(new ProjectAccessDeniedException("revoked"));
        assertThrows(ProjectAccessDeniedException.class,()->exporter.export(actor,project,filter,true));
    }
    @Test void exportPropagatesPermissionDenialInsteadOfReturningAFile() {
        var service = mock(TimeEntryService.class); var tenant = new TenantId("tenant"); var project = new ProjectRef(tenant,"p");
        var actor = new TrustedRequestContext(new SubjectRef("issuer","alice",true),tenant,"request"); var filter = new TimeEntryFilter(null,null,null,null,null);
        when(service.projectPage(any(),any(),any(),any(),anyInt())).thenThrow(new ProjectAccessDeniedException("denied"));
        assertThrows(ProjectAccessDeniedException.class, () -> new TimeEntryCsvExport(service).export(actor,project,filter,true));
    }
    @Test void rejectsRepeatedRecordsEvenWhenPaginationEndsNormally() {
        var service = mock(TimeEntryService.class); var tenant = new TenantId("tenant"); var project = new ProjectRef(tenant,"p");
        var actor = new TrustedRequestContext(new SubjectRef("issuer","alice",true),tenant,"request"); var filter = new TimeEntryFilter(null,null,null,null,null);
        var entry = new TimeEntryView(UUID.randomUUID(),new WorkItemId(UUID.randomUUID()),LocalDate.of(2026,11,19),BigDecimal.ONE,"研发","",1,false);
        var row = new ProjectTimeEntry(entry,"issuer","alice");
        when(service.myPage(eq(actor),eq(project),eq(filter),isNull(),eq(100))).thenReturn(new TimeEntryPage(List.of(row),"next"));
        when(service.myPage(eq(actor),eq(project),eq(filter),eq("next"),eq(100))).thenReturn(new TimeEntryPage(List.of(row),null));
        assertThrows(IllegalArgumentException.class, () -> new TimeEntryCsvExport(service).export(actor,project,filter,false));
    }
    @Test void rejectsCursorCyclesWithoutReadingUntilTheExportLimit() {
        var service = mock(TimeEntryService.class); var tenant = new TenantId("tenant"); var project = new ProjectRef(tenant,"p");
        var actor = new TrustedRequestContext(new SubjectRef("issuer","alice",true),tenant,"request"); var filter = new TimeEntryFilter(null,null,null,null,null);
        var counter = new java.util.concurrent.atomic.AtomicInteger();
        when(service.myPage(any(),any(),any(),any(),anyInt())).thenAnswer(call -> {
            int page=counter.incrementAndGet();var entry=new TimeEntryView(UUID.randomUUID(),new WorkItemId(UUID.randomUUID()),LocalDate.of(2026,11,19),BigDecimal.ONE,"研发","",1,false);
            return new TimeEntryPage(List.of(new ProjectTimeEntry(entry,"issuer","alice")),page==2?"b":"a");
        });
        assertThrows(IllegalArgumentException.class, () -> new TimeEntryCsvExport(service).export(actor,project,filter,false));assertEquals(3,counter.get());
    }
    @Test void refusesAnOversizedExportWithoutReturningPartialData() {
        var service = mock(TimeEntryService.class); var tenant = new TenantId("tenant"); var project = new ProjectRef(tenant,"p");
        var actor = new TrustedRequestContext(new SubjectRef("issuer","alice",true),tenant,"request"); var filter = new TimeEntryFilter(null,null,null,null,null);
        var entry = new TimeEntryView(UUID.randomUUID(),new WorkItemId(UUID.randomUUID()),LocalDate.of(2026,11,19),BigDecimal.ONE,"研发","",1,false);
        var counter = new java.util.concurrent.atomic.AtomicInteger();
        when(service.myPage(any(),any(),any(),any(),anyInt())).thenAnswer(call -> new TimeEntryPage(java.util.stream.IntStream.range(0,100).mapToObj(i -> new ProjectTimeEntry(new TimeEntryView(UUID.randomUUID(),entry.workItemId(),entry.workDate(),entry.hours(),entry.activity(),entry.description(),entry.version(),entry.voided()),"issuer","alice")).toList(), "cursor" + counter.incrementAndGet()));
        assertThrows(IllegalArgumentException.class, () -> new TimeEntryCsvExport(service).export(actor,project,filter,false));
        assertEquals(100, counter.get());
    }
}
