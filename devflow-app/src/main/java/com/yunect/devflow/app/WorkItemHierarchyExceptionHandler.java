package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.workitem.internal.WorkItemConflictException;
import com.yunect.devflow.workitem.api.WorkItemAssigneeUnavailableException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestControllerAdvice(assignableTypes={WorkItemHierarchyController.class,WorkItemTreeController.class,StandaloneWorkItemCreationController.class,WorkItemDependencyController.class,WorkItemWorkflowController.class})
public final class WorkItemHierarchyExceptionHandler {
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler({IllegalArgumentException.class,WorkItemAssigneeUnavailableException.class}) ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler(WorkItemConflictException.class) ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
}
