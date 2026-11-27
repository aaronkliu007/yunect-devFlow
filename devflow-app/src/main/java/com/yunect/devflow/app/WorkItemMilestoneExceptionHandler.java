package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.workitem.internal.WorkItemConflictException;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestControllerAdvice(assignableTypes={WorkItemMilestoneController.class,WorkItemMilestoneReferencesController.class})
public final class WorkItemMilestoneExceptionHandler {
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(IllegalArgumentException.class) ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler({WorkItemConflictException.class,ProjectReleaseVersionConflictException.class,ProjectIterationConflictException.class}) ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
}
