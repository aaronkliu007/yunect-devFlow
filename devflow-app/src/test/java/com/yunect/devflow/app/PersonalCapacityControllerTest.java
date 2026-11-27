package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.time.api.TimeEntryView;
import com.yunect.devflow.workitem.api.WorkItemId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PersonalCapacityControllerTest {
 @Test void sumsVisibleActiveTimeButDoesNotInventCapacity(){var time=mock(PersonalTimeController.class);var auth=mock(JwtAuthenticationToken.class);var date=LocalDate.of(2026,11,22);var project=new ProjectSummary(new ProjectRef(new TenantId("t"),"p"),"项目");var item=new WorkItemId(UUID.randomUUID());var one=new TimeEntryView(UUID.randomUUID(),item,date,new BigDecimal("2.50"),"开发","",1,false);var two=new TimeEntryView(UUID.randomUUID(),item,date,new BigDecimal("1.50"),"测试","",1,false);when(time.collect(auth,date,date,"active",null,null,null,false,false)).thenReturn(new PersonalTimeController.Result(List.of(new PersonalTimeController.Row(project,one,null),new PersonalTimeController.Row(project,two,null)),true));var result=new PersonalCapacityController(time).day(auth,date).result();assertEquals(0,new BigDecimal("4.00").compareTo(result.reportedHours()));assertTrue(result.scopeIncomplete());assertFalse(result.attendanceAvailable());assertFalse(result.reportingComplete());assertNull(result.unattributedHours());}
}
