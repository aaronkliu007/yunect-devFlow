package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.requirement.internal.RequirementConflictException;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestControllerAdvice(assignableTypes={RequirementHierarchyController.class,RequirementTreeController.class})
public final class RequirementHierarchyExceptionHandler {
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(IllegalArgumentException.class) ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler(RequirementConflictException.class) ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
}
