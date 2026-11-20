package com.yunect.devflow.app;
import com.yunect.devflow.personal.api.*;
import com.yunect.devflow.personal.api.PersonalWorkOrderPort.WorkKey;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PersonalWorkOrderControllerTest {
 @Test void verifiesCompleteCurrentAssignedSetBeforeSavingAndAllowsSafeReplay(){
  var ids=mock(OidcContextFactory.class);var portfolio=mock(PersonalPortfolioController.class);var orders=mock(PersonalWorkOrderPort.class);var auth=mock(JwtAuthenticationToken.class);var actor=new SubjectRef("iss","alice",true);var ref=new ProjectRef(new TenantId("t"),"p");var id=UUID.randomUUID();var key=new WorkKey("t","p",id);var request=UUID.randomUUID();var input=new PersonalWorkOrderController.Input(0,request,List.of(key));when(ids.authenticatedSubject(auth)).thenReturn(actor);when(orders.replay(actor,0,request,List.of(key))).thenReturn(Optional.empty());var item=new PersonalPortfolioController.Entry(new ProjectSummary(ref,"项目"),new WorkItemView(new WorkItemId(id),ref,"任务"),WorkItemPriority.NORMAL,null,false,null);when(portfolio.collect(auth)).thenReturn(new PersonalPortfolioController.Result(List.of(item),false,false,0L,false));when(orders.save(actor,0,request,List.of(key))).thenReturn(1L);var controller=new PersonalWorkOrderController(ids,portfolio,orders);controller.save(auth,input);verify(orders).save(actor,0,request,List.of(key));
  when(portfolio.collect(auth)).thenReturn(new PersonalPortfolioController.Result(List.of(item),true,false,0L,false));assertThrows(PersonalWorkOrderConflictException.class,()->controller.save(auth,input));verify(orders,times(1)).save(actor,0,request,List.of(key));when(portfolio.collect(auth)).thenReturn(new PersonalPortfolioController.Result(List.of(),false,false,0L,false));assertThrows(PersonalWorkOrderConflictException.class,()->controller.save(auth,input));when(orders.replay(actor,0,request,List.of(key))).thenReturn(Optional.of(1L));assertThrows(PersonalWorkOrderConflictException.class,()->controller.save(auth,input));when(portfolio.collect(auth)).thenReturn(new PersonalPortfolioController.Result(List.of(item),false,false,1L,false));controller.save(auth,input);verify(orders,times(1)).save(actor,0,request,List.of(key));
 }
}
